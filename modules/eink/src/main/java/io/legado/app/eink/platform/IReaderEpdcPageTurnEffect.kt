package io.legado.app.eink.platform

import android.content.Context
import android.os.Build
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import io.legado.app.eink.contract.EInkHostActivity
import io.legado.app.eink.contract.PageTurnEffectEngine
import io.legado.app.eink.contract.PageTurnRippleMode
import java.lang.reflect.Method

/**
 * 掌阅固件 EPDC PAGE_H 水波纹翻页效果——[PageTurnEffectEngine] 的模块
 * 内置现成实现，install 缺省装配（0.8.4 起，宿主零 bridge 代码）；
 * 水波纹是设备固件能力而非宿主能力，实现自带品牌 + 固件双重门控：
 * 非掌阅固件 [supported] 恒 false（档位行不渲染的诚实降级），掌阅宿主
 * 无需任何装配动作；显式不想要时 install 传 null 关闭。
 *
 * 实现自包含（对拍 qianshang-legado-eink 的 IReaderPageH）：
 * `nativePostCommand("next-effect-type <effect>")` +
 * `setForceNextPostMode(PAGE_H)` 强制下一个提交帧以水波纹波形刷新；
 * effect 编码见 [PageTurnEffectCodes]。
 *
 * 能力判定（[supported]）= 品牌是掌阅 **且** 固件反射探测通过——品牌
 * 字符串对拍掌阅真机崩溃报告（Ocean 5 Pro：MANUFACTURER=iReader /
 * BRAND=iReader），先挡其它厂商恰有同名 EPDCDevice 类的误判，再做
 * 反射探测；判据与屏保能力门控共用 [isIReaderBrand]。
 *
 * 旋转读数：由入口模板基类 [EInkHostActivity] 在 onStart/onStop 经
 * [attachEntryActivity]/[detachEntryActivity] 挂载的前台入口提供——
 * 翻页只发生在入口前台期间，读数必有来源；无入口时按竖屏兜底。
 *
 * 降级语义：任一判定不过、固件方法签名变化或运行期调用失败，均静默
 * no-op（失败闭锁 supportedResult=false，对拍 qianshang 的 initFailed
 * 语义）——效果是纯增益，任何失败都不阻断翻页，也不在无关设备留痕迹。
 */
object IReaderEpdcPageTurnEffect : PageTurnEffectEngine {

    private const val TAG = "PageTurnRipple"

    /** 固件隐藏类（boot classpath，无需 root/权限，仅掌阅固件存在）。 */
    private const val EPDC_CLASS = "android.eink.EPDCDevice"

    // nativePostCommand(String)（旧固件）与 nativePostCommand(String, String[])
    // （Android 14+ 固件）签名并存，运行期择一可用即可。
    private var postCommand: Method? = null
    private var postCommandNative: Method? = null
    private var forceNextMode: Method? = null
    private var probed = false
    private var supportedResult = false

    /** 前台入口（[EInkHostActivity] onStart/onStop 挂载），旋转读数的窗口来源。 */
    private var entryActivity: EInkHostActivity? = null

    override val supported: Boolean
        get() = isIReaderBrand(Build.MANUFACTURER, Build.BRAND) && probe()

    /**
     * 前台入口挂载（[EInkHostActivity] onStart/onStop 调用，主线程生命
     * 周期挂点）。与探测状态互不依赖：入口未挂载只影响旋转读数回落，
     * 不影响能力判定。
     */
    internal fun attachEntryActivity(activity: EInkHostActivity) {
        entryActivity = activity
    }

    /** 前台入口卸载（同上，仅同实例时清除）。 */
    internal fun detachEntryActivity(activity: EInkHostActivity) {
        if (entryActivity === activity) entryActivity = null
    }

    @Synchronized
    private fun probe(): Boolean {
        if (probed) return supportedResult
        probed = true
        supportedResult = runCatching {
            val clazz = Class.forName(EPDC_CLASS)
            postCommandNative = runCatching {
                clazz.getMethod("nativePostCommand", String::class.java, Array<String>::class.java)
            }.getOrNull()
            postCommand = runCatching {
                clazz.getMethod("nativePostCommand", String::class.java)
            }.getOrNull()
            forceNextMode = clazz.getMethod("setForceNextPostMode", Int::class.java)
            (postCommand != null || postCommandNative != null) && forceNextMode != null
        }.onFailure {
            Log.w(TAG, "EPDCDevice probe failed: ${it.message}")
        }.getOrDefault(false)
        return supportedResult
    }

    override fun preparePageTurn(forward: Boolean, mode: PageTurnRippleMode) {
        if (mode == PageTurnRippleMode.OFF) return
        // 整体兜底（契约：任何失败都不阻断翻页）——包括旋转解析在内的
        // 非反射段落同样可能抛（见 currentRotationSnapshot），不允许逃逸成崩溃
        runCatching {
            if (!probe()) return
            val snapshot = currentRotationSnapshot()
            val effect = PageTurnEffectCodes.effectCode(forward, snapshot.rotation, mode)
            val cmd = "next-effect-type $effect"
            if (postCommandNative != null) {
                postCommandNative!!.invoke(null, cmd, null)
            } else {
                postCommand!!.invoke(null, cmd)
            }
            forceNextMode!!.invoke(null, PageTurnEffectCodes.FORCE_NEXT_PAGE_H)
            Log.i(
                TAG,
                "PAGE_H prepared, forward=$forward mode=$mode effect=$effect " +
                    "rotation=${snapshot.rotation}(${snapshot.source})",
            )
        }.onFailure {
            Log.w(TAG, "preparePageTurn failed: ${it.message}")
            // 失败闭锁：签名/权限已破坏，后续翻页与档位行可见性一并降级
            supportedResult = false
        }
    }

    /** 旋转读数（值 + 来源），来源仅供日志核对获取链路。 */
    private data class RotationSnapshot(val rotation: Int, val source: String)

    /**
     * 旋转读数快照。
     *
     * 前台入口经 [Context.getDisplay] 在 API 30+ 上对非 display 关联
     * 上下文**直接抛** UnsupportedOperationException（掌阅 Ocean 5 Pro /
     * Android 14 真机实测），不能取入口的 `applicationContext.display`——
     * 优先经入口 Activity 窗口取，窗口读数不可得时回落入口
     * ApplicationContext 的 WindowManager 默认 Display，再失败按竖屏。
     * 入口包装冻结了 resources.configuration，但 Display 查询读的是显示
     * 设备实时状态，不受冻结影响。
     */
    @Suppress("DEPRECATION")
    private fun currentRotationSnapshot(): RotationSnapshot {
        val entry = entryActivity
        entry?.windowManager?.defaultDisplay?.rotation?.let {
            return RotationSnapshot(it, "activity-window")
        }
        val fallback = (entry?.applicationContext
            ?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.defaultDisplay?.rotation
        return if (fallback != null) {
            RotationSnapshot(fallback, "wm-default")
        } else {
            RotationSnapshot(Surface.ROTATION_0, "assumed-portrait")
        }
    }

    /**
     * 调试用：旋转获取链路的即时读数——**不依赖 EPDC 能力**，任何设备
     * 可触发（入口 onResume / onConfigurationChanged 挂点），供真机验证
     * 旋转后取值是否即时/正确。R8 release 中 Log 整体剥离，实际仅
     * debug / noR8 构建可见；logcat 按 TAG 过滤。
     */
    internal fun debugLogRotation(trigger: String) {
        runCatching {
            val snapshot = currentRotationSnapshot()
            Log.i(TAG, "rotation[$trigger] = ${snapshot.rotation} (${snapshot.source})")
        }.onFailure {
            Log.w(TAG, "rotation snapshot failed: ${it.message}")
        }
    }
}

/**
 * 品牌判定（字符串对拍掌阅真机崩溃报告：MANUFACTURER/BRAND=iReader）。
 * 掌阅固件能力门控共用判据：PAGE_H 水波纹（本文件）与书架锁屏协议
 * （feature/reader/screensaver）各自独立做固件面探测，品牌过滤同源。
 */
internal fun isIReaderBrand(manufacturer: String, brand: String): Boolean =
    manufacturer.equals(IREADER_BRAND, ignoreCase = true) ||
        brand.equals(IREADER_BRAND, ignoreCase = true)

internal const val IREADER_BRAND = "iReader"

/**
 * 掌阅固件 EPDCDevice 水波纹 effect 编码（纯函数，对拍
 * qianshang-legado-eink 的 IReaderPageH / KOReader 方向映射）。
 *
 * effect = 方向码 or 速度位：方向码按 `rotation and 3` 查表
 * （1=右 2=左 3=下 4=上，波纹扫入方向随翻页方向与屏幕旋转变化）；
 * 速度位（对拍 qianshang SPEED_BITS）慢速=128 / 标准=64 / 快速=0。
 * 编码无官方文档，是社区经验值，勿"顺手修正"。
 */
internal object PageTurnEffectCodes {

    /** PAGE_H 波形（水波纹全刷）的 setForceNextPostMode 模式码。 */
    const val FORCE_NEXT_PAGE_H = 0x01000063

    /** 横波方向：前进（下一页，波纹自右向左扫入），下标 = rotation and 3。 */
    private val NEXT_BY_ROTATION = intArrayOf(1, 4, 2, 3)

    /** 横波方向：后退（上一页，波纹自左向右扫入），下标 = rotation and 3。 */
    private val PREV_BY_ROTATION = intArrayOf(2, 3, 1, 4)

    /** 速度位：波形时长/残影表现（对拍 qianshang slow=128 / medium=64 / fast=0）。 */
    private val SPEED_BITS = mapOf(
        PageTurnRippleMode.SLOW to 128,
        PageTurnRippleMode.STANDARD to 64,
        PageTurnRippleMode.FAST to 0,
    )

    fun effectCode(forward: Boolean, rotation: Int, mode: PageTurnRippleMode): Int {
        val table = if (forward) NEXT_BY_ROTATION else PREV_BY_ROTATION
        return table[rotation and 3] or (SPEED_BITS[mode] ?: 0)
    }
}
