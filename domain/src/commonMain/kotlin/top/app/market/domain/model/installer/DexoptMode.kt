package top.app.market.domain.model.installer

enum class DexoptMode(val key: String, val compilerFilter: String?) {
    OFF("off", null),
    VERIFY("verify", "verify"),
    SPEED_PROFILE("speed_profile", "speed-profile"),
    SPEED("speed", "speed");

    companion object {
        fun fromKey(key: String?): DexoptMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}
