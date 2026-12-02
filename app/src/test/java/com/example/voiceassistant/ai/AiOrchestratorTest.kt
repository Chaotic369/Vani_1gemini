package com.example.voiceassistant.ai

import com.example.voiceassistant.config.AiProvidersConfig
import com.example.voiceassistant.config.ChainEntry
import com.example.voiceassistant.config.FailoverPolicy
import com.example.voiceassistant.config.ProviderEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AiOrchestratorTest {

    @Test
    fun failsOverFromFirstProviderToSecondOnError() = runBlocking {
        val client1 = object : AiClient {
            override val provider: String = "groq"
            override suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String {
                throw AiException(AiException.Kind.HTTP, 429, "Rate limited")
            }
            override suspend fun stream(model: String, request: AiRequest, timeoutMs: Long, onDelta: (String) -> Unit): String {
                throw AiException(AiException.Kind.HTTP, 429, "Rate limited")
            }
        }
        val client2 = object : AiClient {
            override val provider: String = "gemini"
            override suspend fun complete(model: String, request: AiRequest, timeoutMs: Long): String {
                return "ok-from-gemini"
            }
            override suspend fun stream(model: String, request: AiRequest, timeoutMs: Long, onDelta: (String) -> Unit): String {
                onDelta("ok-from-gemini")
                return "ok-from-gemini"
            }
        }

        val source = object : AiConfigSource {
            override val aiProviders = AiProvidersConfig(
                providers = mapOf(
                    "groq" to ProviderEntry(baseUrl = "https://example.com/groq"),
                    "gemini" to ProviderEntry(baseUrl = "https://example.com/gemini")
                ),
                pools = mapOf(
                    AiPool.FAST.key to listOf(
                        ChainEntry("groq", "llama-3.1-8b-instant", 1500),
                        ChainEntry("gemini", "gemini-3.1-flash-lite", 2000)
                    )
                ),
                failoverPolicy = FailoverPolicy(maxRetriesPerModel = 0)
            )
        }

        val clients = mapOf("groq" to client1, "gemini" to client2)
        val orchestrator = AiOrchestrator(
            source = source,
            logger = null,
            clientFactory = { name, _ -> clients[name] }
        )

        val res = orchestrator.complete(
            AiPool.FAST,
            AiRequest(messages = listOf(AiMessage("user", "hi")))
        )
        assertEquals("gemini", res.provider)
        assertEquals("ok-from-gemini", res.text)
        assertEquals(1, res.fallbackCount)
    }
}
