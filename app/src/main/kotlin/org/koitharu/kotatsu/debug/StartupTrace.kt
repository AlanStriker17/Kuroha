package org.koitharu.kotatsu.debug

import android.content.Context
import android.util.Log

object StartupTrace {
    private val implClass = runCatching { Class.forName("org.koitharu.kotatsu.debug.StartupTraceImpl") }.getOrNull()
    private val impl = implClass?.getDeclaredConstructor()?.newInstance()
    private val beginM = implClass?.getMethod("begin", Context::class.java, String::class.java)
    private val endM = implClass?.getMethod("end", Context::class.java, String::class.java)
    private val failM = implClass?.getMethod("fail", Context::class.java, String::class.java, Throwable::class.java)

    fun begin(context: Context, step: String) { runCatching { beginM?.invoke(impl, context, step) } }
    fun end(context: Context, step: String) { runCatching { endM?.invoke(impl, context, step) } }
    fun fail(context: Context, step: String, throwable: Throwable) { runCatching { failM?.invoke(impl, context, step, throwable) } }
    fun log(tag: String, msg: String) { Log.e(tag, msg) }
}
