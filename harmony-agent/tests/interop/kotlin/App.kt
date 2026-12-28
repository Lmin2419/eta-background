// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package io.github.mangi.eta.core
object AppStrings { fun get(id:Int,fallback:String,vararg args:Any)=fallback }
object AndroidAgentLogger { fun warn(message:String){System.err.println(message)}; fun error(message:String){System.err.println(message)} }
fun Throwable.safeLogType()=javaClass.name
fun Throwable.safeStackTrace()=stackTraceToString()
