package com.projectp.tvremote.data

import kotlinx.serialization.Serializable

@Serializable
data class PairedTv(
    val id: String, // server cert fingerprint
    val name: String,
    val host: String,
    val port: Int = 6466,
    /**
     * The TV's mDNS service name, used to find the TV again after its IP address changes. Kept
     * apart from [name], which the user may edit. Null until known (e.g. a TV added by IP address).
     */
    val serviceName: String? = null,
)

@Serializable
data class Shortcut(val id: String, val label: String, val link: String, val iconKey: String? = null)

enum class ControlMode { DPAD, TOUCHPAD }

data class Settings(
    val controlMode: ControlMode = ControlMode.DPAD,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = true,
)
