package app.pixelmark.hylo.core.network.demo

object DemoModeConstants {
    const val DEMO_MACHINE_ID: String = "__hylo_demo__"
    const val DEMO_MACHINE_DISPLAY_NAME: String = "Hylo Demo Studio"
    const val DEMO_HOST: String = "demo.hylo.invalid"
    const val DEMO_BASE_URL: String = "https://demo.hylo.invalid"
    const val DEMO_INBOX_HOST: String = "inbox.demo.hylo.invalid"
    const val DEMO_INBOX_BASE_URL: String = "https://inbox.demo.hylo.invalid"
    const val DEMO_SENTINEL_TOKEN: String = "demo-offline-local"
    const val DEMO_DEVICE_ID: String = "demo-device"
    const val DEMO_DEVICE_NAME: String = "Offline Demo"
    const val DEMO_AUTH_PROVIDER: String = "offline-demo"
    const val DEMO_GENUI_BOARD_ID: String = "d0000001"
    const val DEMO_KANBAN_BOARD_SLUG: String = "demo-sprint"
    const val DEMO_WORKSPACE_ROOT: String = "/home/demo/project"
    const val DEMO_ROOM_ID: String = "demo-room-launch"

    const val SESSION_BRIEF_ID: String = "demo-sess-brief"
    const val SESSION_ARCH_ID: String = "demo-sess-arch"
    const val SESSION_CRON_ID: String = "demo-sess-cron"
    const val SESSION_OPS_ID: String = "demo-sess-ops"
    const val SESSION_ARCHIVE_ID: String = "demo-sess-archive"
    const val SESSION_DESIGN_ID: String = "demo-sess-design"

    fun isDemoMachineId(machineId: String?): Boolean =
        machineId != null && machineId == DEMO_MACHINE_ID

    fun isDemoHost(host: String?): Boolean =
        host != null && (
            host.equals(DEMO_HOST, ignoreCase = true) ||
                host.equals(DEMO_INBOX_HOST, ignoreCase = true)
            )
}
