package io.github.mangi.eta.testing

import io.github.mangi.eta.core.AgentLogger

internal object NoopLogger : AgentLogger {
    override fun debug(message: () -> String) = Unit
    override fun info(message: String) = Unit
    override fun warn(message: String) = Unit
    override fun error(message: String, throwable: Throwable?) = Unit
}
