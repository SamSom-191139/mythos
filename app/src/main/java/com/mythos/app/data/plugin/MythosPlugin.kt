package com.mythos.app.data.plugin

import com.mythos.app.data.model.ProviderCategory
import kotlinx.serialization.Serializable

@Serializable
data class MythosPlugin(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val category: ProviderCategory = ProviderCategory.ALL,
    val sourceUrl: String = "",
    val script: String,
    val enabled: Boolean = true,
    val isNuvio: Boolean = false
) {
    companion object {
        const val SAFAA_SALAM_REPO_URL =
            "https://raw.githubusercontent.com/SafaaSalam/Arabic-Nuvio/main/manifest.json"
        const val MYTHOS_REPO_URL =
            "https://raw.githubusercontent.com/SamSom-191139/mythos/main/plugins/manifest.json"

        /**
         * Parses optional header comments from a Mythos JS plugin:
         * // @id myplugin
         * // @name My Plugin
         * // @version 1.0.0
         * // @category ANIME | MOVIES_TV | ALL
         */
        fun fromScript(
            script: String,
            sourceUrl: String = "",
            isNuvio: Boolean = false
        ): MythosPlugin {
            fun tag(key: String): String? =
                Regex("""//\s*@$key\s+(.+)""", RegexOption.IGNORE_CASE)
                    .find(script)?.groupValues?.getOrNull(1)?.trim()

            val id = tag("id") ?: "plugin_${sourceUrl.hashCode()}"
            val name = tag("name") ?: "Custom JS Plugin"
            val version = tag("version") ?: "1.0.0"
            val catRaw = tag("category")?.uppercase()
            val category = ProviderCategory.entries.firstOrNull { it.name == catRaw }
                ?: ProviderCategory.ALL

            return MythosPlugin(
                id = id,
                name = name,
                version = version,
                category = category,
                sourceUrl = sourceUrl,
                script = script,
                enabled = true,
                isNuvio = isNuvio
            )
        }
    }
}
