package com.gresoft.remote.data

enum class AlarmAction(
    val wire: String,
    val defaultByte: Int,
    val label: String,
    val description: String
) {
    LOCK("lock", 0x80, "Cerrar", "Activa la alarma y cierra los seguros."),
    UNLOCK("unlock", 0x40, "Abrir", "Desactiva la alarma y abre los seguros."),
    TRUNK("trunk", 0x30, "Maletero", "Abre el maletero / cajuela."),
    FIND("find", 0x10, "Alarma", "Hace sonar la sirena / localiza el carro."),
    MUTE("mute", 0x20, "Silenciar", "Arma o silencia la alarma sin pitido."),
    // Comando de aprendizaje: solo se dispara desde el teléfono (nunca por SPP remoto).
    STUDY("study", 0x17, "Código de estudio", "Vincula este código con el módulo del carro.");

    val isRemoteAllowed: Boolean get() = this != STUDY

    companion object {
        val defaults: Map<String, Int> = values().associate { it.wire to it.defaultByte }
        val primaryGrid: List<AlarmAction> = listOf(LOCK, UNLOCK, TRUNK, FIND)
        fun fromWire(value: String): AlarmAction? = values().firstOrNull { it.wire == value }
    }
}
