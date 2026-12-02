package com.example.voiceassistant.config

import android.content.Context
import com.example.voiceassistant.ai.AiConfigSource
import com.example.voiceassistant.macro.Macro
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages layered JSON configs: defaults -> bundled assets -> user-saved files -> overrides.json.
 * Implements [AiConfigSource] for [com.example.voiceassistant.ai.AiOrchestrator].
 */
class ConfigManager(context: Context) : AiConfigSource {
    private val appContext = context.applicationContext
    private val store = AtomicJsonStore(File(appContext.filesDir, "config_store"))
    private val versioning = ConfigVersioning(File(appContext.filesDir, "config_history"))

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Volatile
    var global: GlobalConfig = GlobalConfig()
        private set

    @Volatile
    override var aiProviders: AiProvidersConfig = AiProvidersConfig()
        private set

    @Volatile
    var commands: CommandsConfig = CommandsConfig()
        private set

    private val _apps = ConcurrentHashMap<String, AppConfig>()
    val apps: Map<String, AppConfig> get() = _apps

    private val _macros = ConcurrentHashMap<String, Macro>()
    val macros: Map<String, Macro> get() = _macros

    @Volatile
    private var loaded = false

    @Synchronized
    fun load() {
        val overridesObj = readMergedObject("config/overrides.json", "overrides.json")
        val globalObj = ConfigMerger.merge(
            readMergedObject("config/global.json", "global.json"),
            overridesObj.let { ov ->
                val subset = LinkedHashMap<String, JsonElement>()
                ov["engine"]?.let { subset["engine"] = it }
                ov["security"]?.let { subset["safety"] = it }
                if (subset.isEmpty()) null else JsonObject(subset)
            }
        )
        global = decodeOrDefault(globalObj, GlobalConfig())

        val aiObj = readMergedObject("config/ai_providers.json", "ai_providers.json")
        aiProviders = decodeOrDefault(aiObj, AiProvidersConfig())

        val cmdObj = readMergedObject("config/commands.json", "commands.json")
        commands = decodeOrDefault(cmdObj, CommandsConfig())

        _apps.clear()
        val appOverrides = overridesObj["apps"] as? JsonObject
        val assetAppNames = runCatching { appContext.assets.list("config/apps").orEmpty().toList() }
            .getOrDefault(emptyList())
            .filter { it.endsWith(".json") }
        val localAppNames = store.listFiles("apps").map { it.name }
        val allAppFiles = (assetAppNames + localAppNames).distinct()
        for (fileName in allAppFiles) {
            val id = fileName.removeSuffix(".json")
            val merged = ConfigMerger.merge(
                readMergedObject("config/apps/$fileName", "apps/$fileName"),
                appOverrides?.get(id) as? JsonObject
            )
            val parsed = decodeOrDefault(merged, AppConfig())
            _apps[id] = parsed
        }

        _macros.clear()
        val assetMacros = runCatching { appContext.assets.list("config/macros").orEmpty().toList() }
            .getOrDefault(emptyList())
            .filter { it.endsWith(".json") }
        val localMacros = store.listFiles("macros").map { it.name }
        for (fileName in (assetMacros + localMacros).distinct()) {
            val obj = readMergedObject("config/macros/$fileName", "macros/$fileName")
            if (obj.isNotEmpty()) {
                runCatching { json.decodeFromJsonElement<Macro>(obj) }.getOrNull()?.let { m ->
                    if (m.id.isNotBlank()) _macros[m.id] = m
                }
            }
        }
        loaded = true
    }

    fun ensureLoaded() {
        if (!loaded) load()
    }

    fun allApps(): Collection<AppConfig> {
        ensureLoaded()
        return _apps.values
    }

    fun appEntryForPackage(pkg: String?): Pair<String, AppConfig>? {
        ensureLoaded()
        if (pkg.isNullOrBlank()) return null
        return _apps.entries.firstOrNull { (_, cfg) ->
            cfg.packageName == pkg || pkg in cfg.match.packages
        }?.toPair()
    }

    fun saveMacro(macro: Macro): Boolean {
        val safeId = macro.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val relPath = "macros/$safeId.json"
        val content = json.encodeToString(macro)
        versioning.snapshot(relPath, content)
        val ok = store.writeAtomic(relPath, content)
        if (ok) _macros[macro.id] = macro
        return ok
    }

    fun saveAppConfig(appId: String, cfg: AppConfig): Boolean {
        val safeId = appId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val relPath = "apps/$safeId.json"
        val content = json.encodeToString(cfg)
        versioning.snapshot(relPath, content)
        val ok = store.writeAtomic(relPath, content)
        if (ok) _apps[appId] = cfg
        return ok
    }

    fun saveCommands(cfg: CommandsConfig): Boolean {
        val relPath = "commands.json"
        val content = json.encodeToString(cfg)
        versioning.snapshot(relPath, content)
        val ok = store.writeAtomic(relPath, content)
        if (ok) commands = cfg
        return ok
    }

    fun updateSelectorCache(appId: String, stepKey: String, spec: TargetSpec): Boolean {
        val existing = _apps[appId] ?: return false
        val updated = existing.copy(
            version = existing.version + 1,
            selectorCache = existing.selectorCache + (stepKey to spec)
        )
        return saveAppConfig(appId, updated)
    }

    private fun readMergedObject(assetPath: String, localRelPath: String): JsonObject {
        val assetObj = readAssetJson(assetPath)
        val localObj = store.readText(localRelPath)?.let { parseObject(it) }
        return ConfigMerger.merge(assetObj, localObj)
    }

    private fun readAssetJson(assetPath: String): JsonObject {
        return runCatching {
            val raw = appContext.assets.open(assetPath).bufferedReader().use { it.readText() }
            parseObject(raw)
        }.getOrDefault(JsonObject(emptyMap()))
    }

    private fun parseObject(raw: String): JsonObject {
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    }

    private inline fun <reified T> decodeOrDefault(obj: JsonObject, default: T): T {
        if (obj.isEmpty()) return default
        return runCatching { json.decodeFromJsonElement<T>(obj) }.getOrDefault(default)
    }
}
