package top.app.market.domain.model.install

data class InstallOptions(
    val disableVerification: Boolean = true,
    val allowDowngrade: Boolean = true,
    val allowTestOnly: Boolean = true,
    val bypassLowTargetSdk: Boolean = true,
    val grantAllPermissions: Boolean = false,
    val dontKillApp: Boolean = false,
    val installAllUsers: Boolean = false,
    val smartAbiOverride: Boolean = true,
    val block64To32Downgrade: Boolean = true,
)
