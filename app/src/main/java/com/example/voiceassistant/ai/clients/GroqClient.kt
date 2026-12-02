package com.example.voiceassistant.ai.clients

import com.example.voiceassistant.config.ProviderEntry

/** Groq's OpenAI-compatible REST API (fast open models, used first for routing/parsing). */
class GroqClient(
    entry: ProviderEntry,
    keyProvider: () -> String?
) : OpenAiCompatClient(
    provider = "groq",
    baseUrl = entry.baseUrl,
    extraHeaders = entry.defaultHeaders,
    keyProvider = keyProvider
)
