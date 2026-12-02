package com.example.voiceassistant.ai.clients

import com.example.voiceassistant.config.ProviderEntry

/** Grok via xAI's OpenAI-compatible chat completions endpoint. */
class XAiClient(
    entry: ProviderEntry,
    keyProvider: () -> String?
) : OpenAiCompatClient(
    provider = "xai",
    baseUrl = entry.baseUrl,
    extraHeaders = entry.defaultHeaders,
    keyProvider = keyProvider
)
