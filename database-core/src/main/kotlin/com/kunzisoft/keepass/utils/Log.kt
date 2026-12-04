package com.kunzisoft.keepass.utils

import java.util.logging.Level
import java.util.logging.Logger

object Log {
    private val logger = Logger.getLogger("KeePassDX")

    fun d(tag: String, message: String) = logger.log(Level.FINE, "[$tag] $message")
    fun i(tag: String, message: String) = logger.log(Level.INFO, "[$tag] $message")
    fun w(tag: String, message: String, throwable: Throwable? = null) =
        logger.log(Level.WARNING, "[$tag] $message", throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) =
        logger.log(Level.SEVERE, "[$tag] $message", throwable)
}
