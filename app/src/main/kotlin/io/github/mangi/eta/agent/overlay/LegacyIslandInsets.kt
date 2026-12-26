package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.Region
import android.view.View
import android.view.ViewTreeObserver
import java.lang.reflect.Proxy
import java.util.WeakHashMap
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Android 11、12 的无障碍浮层。和输入法一样，窗口只在指定的区域收触摸。
 * 建窗口前先验证能注册和注销。拿不到这组接口时用小窗口，不在状态栏上留一整条透明的触摸区。
 */
internal object LegacyIslandInsets {
    private class Access {
        private val observer = ViewTreeObserver::class.java
        private val add = observer.methods.single { it.name == "addOnComputeInternalInsetsListener" }
        private val remove = observer.methods.single { it.name == "removeOnComputeInternalInsetsListener" }
        private val type = add.parameterTypes.single()
        private val info = type.methods.single { it.name == "onComputeInternalInsets" }.parameterTypes.single()
        private val mode = info.getField("TOUCHABLE_INSETS_REGION").getInt(null)
        private val setInsets = info.getMethod("setTouchableInsets", Int::class.javaPrimitiveType)
        private val touch = info.getField("touchableRegion")

        fun register(tree: ViewTreeObserver, region: Region): Any {
            val listener = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
                when (method.name) {
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "IslandTouchRegion"
                    "onComputeInternalInsets" -> {
                        val insets = args!![0]
                        setInsets.invoke(insets, mode)
                        (touch.get(insets) as Region).set(region)
                        null
                    }
                    else -> null
                }
            }
            add.invoke(tree, listener)
            return listener
        }

        fun unregister(tree: ViewTreeObserver, listener: Any) {
            if (tree.isAlive) remove.invoke(tree, listener)
        }
    }

    private val access by lazy {
        runCatching { Access() }.recoverCatching {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/view/ViewTreeObserver;->addOnComputeInternalInsetsListener",
                "Landroid/view/ViewTreeObserver;->removeOnComputeInternalInsetsListener",
                "Landroid/view/ViewTreeObserver\$InternalInsetsInfo;",
                "Landroid/view/ViewTreeObserver\$OnComputeInternalInsetsListener;",
            )
            Access()
        }.getOrNull()
    }
    private var tested: Boolean? = null

    fun available(context: Context): Boolean = tested ?: runCatching {
        val api = checkNotNull(access)
        val tree = View(context).viewTreeObserver
        api.unregister(tree, api.register(tree, Region()))
        true
    }.getOrDefault(false).also { tested = it }

    // 一扇窗只注册一次。收起、展开、进入全屏只更新同一个 Region。
    private val regions = WeakHashMap<View, Region>()

    fun update(view: View, next: Region) {
        val api = access ?: return
        val region = regions[view] ?: Region().also { current ->
            val listener = runCatching { api.register(view.viewTreeObserver, current) }.getOrNull() ?: return
            regions[view] = current
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    regions.remove(v)
                    runCatching { api.unregister(v.viewTreeObserver, listener) }
                }
            })
        }
        region.set(next)
        view.requestLayout()
    }
}
