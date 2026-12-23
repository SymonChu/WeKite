package com.github.wekite.features.items.beautify

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Contacts
import com.composables.icons.materialsymbols.outlined.Explore
import com.composables.icons.materialsymbols.outlined.Home
import com.composables.icons.materialsymbols.outlined.Person
import com.composables.icons.materialsymbols.outlinedfilled.Contacts
import com.composables.icons.materialsymbols.outlinedfilled.Explore
import com.composables.icons.materialsymbols.outlinedfilled.Home
import com.composables.icons.materialsymbols.outlinedfilled.Person
import dev.ujhhgtg.reflekt.firstMethod
import dev.ujhhgtg.reflekt.reflekt
import dev.ujhhgtg.reflekt.utils.toClass
import com.github.wekite.dexkit.abc.IResolveDex
import com.github.wekite.dexkit.dsl.dexMethod
import com.github.wekite.features.api.ui.WeMainActivityBeautifyApi
import com.github.wekite.features.core.ClickableFeature
import com.github.wekite.features.core.Feature
import com.github.wekite.preferences.WePrefs.Companion.prefOption
import com.github.wekite.ui.content.AlertDialogContent
import com.github.wekite.ui.content.Button
import com.github.wekite.ui.content.DefaultColumn
import com.github.wekite.ui.content.FloatingBottomBar
import com.github.wekite.ui.content.FloatingBottomBarDefaults
import com.github.wekite.ui.content.FloatingBottomBarItem
import com.github.wekite.ui.content.TextButton
import com.github.wekite.ui.content.rememberViewBackdrop
import com.github.wekite.ui.content.dialogSliderColors
import com.github.wekite.ui.content.dialogSwitchColors
import com.github.wekite.ui.content.dialogListItemColors
import com.github.wekite.ui.utils.InjectedUiTheme
import com.github.wekite.ui.utils.LifecycleOwnerProvider
import com.github.wekite.ui.utils.setLifecycleOwner
import com.github.wekite.ui.utils.showComposeDialog
import com.github.wekite.ui.utils.theme.SeedResolver
import com.github.wekite.ui.utils.theme.ThemeSettings
import com.github.wekite.utils.WeLogger
import com.github.wekite.utils.reflection.bool
import com.github.wekite.utils.reflection.int
import kotlin.math.roundToInt

@Feature(name = "美化首页底部导航栏", categories = ["界面美化"], description = "将首页底部导航栏替换为 Material Design 或 Backdrop 风格")
object ReplaceNavigationBar : ClickableFeature(), IResolveDex {

    private const val TAG = "ReplaceNavigationBar"

    private data class NavItem(
        val outlined: ImageVector,
        val filled: ImageVector,
        val label: String
    )

    @Stable
    private val TAB_ITEMS = listOf(
        NavItem(MaterialSymbols.Outlined.Home, MaterialSymbols.OutlinedFilled.Home, "主页"),
        NavItem(MaterialSymbols.Outlined.Contacts, MaterialSymbols.OutlinedFilled.Contacts, "通讯录"),
        NavItem(MaterialSymbols.Outlined.Explore, MaterialSymbols.OutlinedFilled.Explore, "发现"),
        NavItem(MaterialSymbols.Outlined.Person, MaterialSymbols.OutlinedFilled.Person, "我")
    )

    private var useFloating by prefOption("nav_bar_use_floating", false)
    private var useBackdrop by prefOption("nav_bar_use_backdrop", false)
    private var animatePageChange by prefOption("nav_bar_animate_page_change", true)
    private var showFinderBadge by prefOption("nav_bar_show_finder_badge", true)
    private var hideLabels by prefOption("nav_bar_hide_labels", false)
    private var blurRadius by prefOption("nav_bar_blur_radius", 8)

    private const val MIN_BLUR_RADIUS = 0
    private const val MAX_BLUR_RADIUS = 40

    // Matches the double-tap threshold WeChat's own tab listener (f8/r8) uses.
    private const val DOUBLE_TAP_WINDOW_MS = 300L

    override fun onEnable() {
        WeMainActivityBeautifyApi.methodDoOnCreate.hookAfter {
            val activity = thisObject!!.reflekt()
                .firstField {
                    type = "com.tencent.mm.ui.MMFragmentActivity"
                }
                .get()!! as Activity
            val viewPager = thisObject!!.reflekt()
                .firstField {
                    name = "mViewPager"
                }
                .get()!! as ViewGroup
            val tabsAdapter = thisObject!!.reflekt()
                .firstField {
                    name = "mTabsAdapter"
                }
                .get()!!
            val methodOnTabClick = tabsAdapter.reflekt()
                .firstMethod {
                    name = "onTabClick"
                }.self

            // 页面切换动画: 微信切 tab 时 WxViewPager.setCurrentItem 第二个参数是 smoothScroll,
            // 微信恒传 false (点击直接跳转), 翻成 true 即滑动切换。guard 只在用户点击我们
            // 底栏标签(即 navigateToTabAnimated)时生效, 避免首次布局/状态恢复路径也被翻成动画。
            val animatePageChangeEnabled = animatePageChange
            val programmaticTabChange = ThreadLocal.withInitial { false }
            val navigateToTabAnimated = { index: Int ->
                if (animatePageChangeEnabled) programmaticTabChange.set(true)
                try {
                    methodOnTabClick.invoke(tabsAdapter, index)
                } finally {
                    programmaticTabChange.remove()
                }
            }
            if (animatePageChangeEnabled) {
                "com.tencent.mm.ui.mogic.WxViewPager".toClass().reflekt().apply {
                    listOf("setCurrentItem", "setCurrentItemNotify").forEach { methodName ->
                        firstMethod {
                            name = methodName
                            parameters(int, bool)
                        }.hookBefore(priority = 100) {
                            if (programmaticTabChange.get() != true) return@hookBefore
                            args[1] = true
                        }
                    }
                }
            }

            val viewParent = viewPager.parent as ViewGroup

            // 查找微信原底栏: 与上游 wekit 一致, 底栏是 viewParent 的第 1 个子视图
            // (LauncherUIBottomTabView), 直接取该索引; 若布局改版导致索引取错
            // (非 ViewGroup / 越界), 回退按类名遍历查找。
            fun findBottomTabView(): ViewGroup? {
                val first = viewParent.getChildAt(1)
                if (first is ViewGroup) return first
                for (i in 0 until viewParent.childCount) {
                    val child = viewParent.getChildAt(i)
                    if (child != null && child.javaClass.name.contains("LauncherUIBottomTabView")) {
                        return child as? ViewGroup
                    }
                }
                return null
            }

            // 强制隐藏微信原底栏 (上游 wekit 实现): removeAllViews + GONE。
            val forceHideBottomTab = {
                val bottomTab = findBottomTabView()
                if (bottomTab != null) {
                    WeLogger.i(
                        TAG,
                        "forceHideBottomTab: ${bottomTab.javaClass.name} children=${(bottomTab as? ViewGroup)?.childCount}"
                    )
                    bottomTab.removeAllViews()
                    bottomTab.visibility = View.GONE
                } else {
                    WeLogger.i(TAG, "forceHideBottomTab: bottom tab view NOT found")
                }
            }

            // WeChat's original bottom tab (LauncherUIBottomTabView) is kept alive — we only
            // clear its children below — so its own OnClickListener (an `f8`/`r8` instance)
            // survives with its double-tap state machine and the LiveData event it fires.
            // Double-tapping the Chat tab makes that listener fire WeChat's "scroll to next
            // unread conversation" event, which MainUI already observes. We capture the
            // listener and replay two rapid clicks to reproduce that behaviour, so we don't
            // have to resolve the fully-obfuscated event class ourselves.
            val bottomTabClickListener = runCatching {
                findBottomTabView()?.reflekt()
                    ?.firstField { type = View.OnClickListener::class }
                    ?.get() as? View.OnClickListener
            }.getOrNull()
            val doubleTapProbeView = View(activity).apply { tag = 0 }

            var lastHomeTapUptime = 0L
            val onTabClicked = { index: Int ->
                if (index == 0 && bottomTabClickListener != null &&
                    SystemClock.uptimeMillis() - lastHomeTapUptime <= DOUBLE_TAP_WINDOW_MS
                ) {
                    // Second tap on the Chat tab within the double-tap window: drive WeChat's
                    // own listener twice so its internal timing check trips and fires the
                    // scroll-to-next-unread event.
                    bottomTabClickListener.onClick(doubleTapProbeView)
                    bottomTabClickListener.onClick(doubleTapProbeView)
                    lastHomeTapUptime = SystemClock.uptimeMillis()
                } else {
                    navigateToTabAnimated(index)
                    lastHomeTapUptime = if (index == 0) SystemClock.uptimeMillis() else 0L
                }
            }

            val lifecycleOwner = LifecycleOwnerProvider.lifecycleOwner
            findBottomTabView()?.setLifecycleOwner(lifecycleOwner)

            val selectedPageIndexState = mutableIntStateOf(0)
            val scrollOffsetState = mutableFloatStateOf(0f)
            // Settled page index: only advances once the pager comes to rest on a page
            // (positionOffset == 0). The floating bar highlights from this so the tab
            // change happens *after* the content stops in both directions. The raw
            // `position` above flips to the target the instant a backward swipe starts,
            // which would move the pill early; the NavigationBar branch still needs that
            // raw value for its scroll-driven color cross-fade.
            val settledPageIndexState = mutableIntStateOf(0)
            // Target page as soon as it's decided: immediately on a tab tap, and at the
            // half-way crossing during a finger swipe. Drives the discrete spring so a tap
            // still bulges + slides the pill instead of teleporting.
            val targetPageIndexState = mutableIntStateOf(0)
            // True only while the pager is being moved by a finger (SCROLL_STATE_DRAGGING),
            // through to the follow-on settle. A tab tap smooth-scrolls (SETTLING) without
            // ever passing through DRAGGING, so it stays false and takes the spring path.
            val isSwipingState = mutableStateOf(false)
            var pageDidDrag = false

            tabsAdapter.reflekt()
                .firstMethod { name = "onPageScrolled" }
                .hookBefore {
                    val position = args[0] as Int
                    val positionOffset = args[1] as Float

                    selectedPageIndexState.intValue = position
                    scrollOffsetState.floatValue = positionOffset
                    if (positionOffset == 0f) {
                        settledPageIndexState.intValue = position
                    }
                }

            tabsAdapter.reflekt()
                .firstMethod { name = "onPageSelected" }
                .hookBefore {
                    targetPageIndexState.intValue = args[0] as Int
                }

            tabsAdapter.reflekt()
                .firstMethod { name = "onPageScrollStateChanged" }
                .hookBefore {
                    when (args[0] as Int) {
                        1 -> { // DRAGGING: finger is moving the pager
                            pageDidDrag = true
                            isSwipingState.value = true
                        }

                        2 -> { // SETTLING: keep tracking only if this settle came from a drag
                            isSwipingState.value = pageDidDrag
                        }

                        else -> { // IDLE
                            isSwipingState.value = false
                            pageDidDrag = false
                        }
                    }
                }

            val useFloating = useFloating
            val useBackdrop = useBackdrop
            val showFinderBadge = showFinderBadge
            val hideLabels = hideLabels
            val blurRadius = blurRadius

            val composeView = ComposeView(activity).apply {
                setLifecycleOwner(lifecycleOwner)

                setContent {
                    InjectedUiTheme {
                        val view = LocalView.current

                        // Long-press "发现" tab to jump straight into the improved timeline.
                        val openImproveSnsTimeline = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            activity.startActivity(
                                Intent().setClassName(
                                    "com.tencent.mm",
                                    "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI"
                                )
                            )
                        }

                        var selectedIndex by selectedPageIndexState
                        val settledIndex by settledPageIndexState
                        val targetIndex by targetPageIndexState
                        val unreadCount by unreadCountState
                        val finderUnreadCount by finderUnreadCountState
                        val showFinderDot by showFinderDotState
                        val contactUnreadCount by contactUnreadCountState

                        // 诊断: 红点/角标状态到达 UI 层时的实际值。数据 hook 与 Compose 渲染
                        // 分居两处, 少了这条日志就分不清「数据没到」还是「到了没画」。
                        LaunchedEffect(showFinderDot, finderUnreadCount, showFinderBadge) {
                            WeLogger.i(
                                TAG,
                                "finder badge state:" +
                                    " dot=$showFinderDot finderUnread=$finderUnreadCount" +
                                    " showBadge=$showFinderBadge useFloating=$useFloating useBackdrop=$useBackdrop"
                            )
                        }

                        val isDark = isSystemInDarkTheme()
                        val backgroundColor = if (isDark) Color(0xFF191919) else Color(0xFFF7F7F7)
                        // Accent colour for the injected bar.
                        //
                        // The bar is part of WeChat's own UI, so it must obey the SAME gate as every
                        // other injected surface: `applyToWechat && customColor`
                        // (see InjectedUiTheme, MonetEngine, SeedResolver). Testing only
                        // `customColor` made the floating bar follow the custom accent while the
                        // rest of WeChat stayed untouched — i.e. the "同时对微信生效" switch looked
                        // ignored. When the gate is off we use the miuix default blue, matching the
                        // module's own palette rather than WeChat green (which InjectedUiTheme would
                        // otherwise impose and which would clash with the settings page).
                        val customIntoWechat = ThemeSettings.applyToWechat && ThemeSettings.customColor
                        val activeColor = if (customIntoWechat) {
                            SeedResolver.materialScheme(SeedResolver.customSeed(activity, isDark), isDark).primary
                        } else {
                            if (isDark) Color(0xFF277AF7) else Color(0xFF3482FF)
                        }
                        val inactiveColor = if (isDark) Color(0xFF999999) else Color(0xFF181818)

                        if (!useFloating) {
                            val offset by scrollOffsetState
                            NavigationBar(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                containerColor = backgroundColor
                            ) {
                                TAB_ITEMS.forEachIndexed { index, item ->
                                    val isSelected = index == selectedIndex
                                    val isNext = index == selectedIndex + 1

                                    val tint = when {
                                        isSelected -> lerpColor(
                                            activeColor,
                                            inactiveColor,
                                            offset
                                        )

                                        isNext -> lerpColor(
                                            inactiveColor,
                                            activeColor,
                                            offset
                                        )

                                        else -> inactiveColor
                                    }

                                    val showFilled = if (offset < 0.5f) isSelected else isNext

                                    NavigationBarItem(
                                        selected = isSelected && offset < 0.5f,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            onTabClicked(index)
                                        },
                                        modifier = if (index == 2) Modifier.onLongPress(openImproveSnsTimeline) else Modifier,
                                        icon = {
                                            BadgedBox(
                                                badge = {
                                                    if (index == 0 && unreadCount > 0) {
                                                        Badge(containerColor = Color(0xFFFF3B30)) {
                                                            Text(
                                                                if (unreadCount <= 99) unreadCount.toString() else "99+",
                                                                color = Color.White, fontSize = 10.sp
                                                            )
                                                        }
                                                    } else if (index == 1 && contactUnreadCount > 0) {
                                                        Badge(containerColor = Color(0xFFFF3B30)) {
                                                            Text(
                                                                if (contactUnreadCount <= 99) contactUnreadCount.toString() else "99+",
                                                                color = Color.White, fontSize = 10.sp
                                                            )
                                                        }
                                                    } else if (index == 2 && showFinderBadge) {
                                                        if (finderUnreadCount > 0) {
                                                            Badge(containerColor = Color(0xFFFF3B30)) {
                                                                Text(
                                                                    if (finderUnreadCount <= 99) finderUnreadCount.toString() else "99+",
                                                                    color = Color.White, fontSize = 10.sp
                                                                )
                                                            }
                                                        } else if (showFinderDot) {
                                                            Badge(containerColor = Color(0xFFFF3B30))
                                                        }
                                                    }
                                                }
                                            ) {
                                                Crossfade(
                                                    targetState = showFilled,
                                                    animationSpec = tween(200),
                                                    label = "navIcon"
                                                ) { filled ->
                                                    Icon(
                                                        imageVector = if (filled) item.filled else item.outlined,
                                                        contentDescription = item.label,
                                                        tint = tint
                                                    )
                                                }
                                            }
                                        },
                                        label = null,
                                        alwaysShowLabel = false,
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = activeColor.copy(alpha = 0.15f),
                                            selectedIconColor = activeColor,
                                            unselectedIconColor = inactiveColor,
                                            selectedTextColor = activeColor,
                                            unselectedTextColor = inactiveColor
                                        )
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FloatingBottomBar(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                        )
                                        .padding(
                                            bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues()
                                                .calculateBottomPadding()
                                        ),
                                    // Telegram 风格: 横跨大部分屏幕宽度、更矮的悬浮胶囊
                                    fullWidth = true,
                                    // Spring target: on a tap this is the tapped tab, so the
                                    // pill bulges and slides across. During a swipe the gate
                                    // below hands position control to `progress` instead.
                                    selectedIndex = { targetIndex },
                                    // Drive the indicator from the pager's live fractional
                                    // scroll position so the pill tracks the content 1:1 in
                                    // both directions, like the non-floating bar's crossfade.
                                    progress = { selectedIndex + scrollOffsetState.floatValue },
                                    isTracking = { isSwipingState.value },
                                    onSelected = { navigateToTabAnimated(it) },
                                    // In glass mode the pill covers the selected tab and eats
                                    // the tap before the item's onClick can run, so tapping /
                                    // double-tapping the current tab (e.g. Home) would do
                                    // nothing. Route that tap through the same haptic + tab
                                    // handler the items use, restoring double-tap-to-next-unread.
                                    onTabReselected = { index ->
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        onTabClicked(index)
                                    },
                                    // Long-pressing the "发现" tab while it is already selected:
                                    // the pill sits on top and eats the event, so the item's
                                    // onLongPress modifier never fires — forward it here instead.
                                    onTabReselectedLongPress = { index ->
                                        if (index == 2) openImproveSnsTimeline()
                                    },
                                    // Sample WeChat's real content (native ViewPager) into the
                                    // glass. rememberLayerBackdrop would only capture Compose
                                    // pixels, of which there are none behind this overlay bar.
                                    backdrop = rememberViewBackdrop(viewPager),
                                    tabsCount = TAB_ITEMS.size,
                                    isBlurEnabled = useBackdrop,
                                    blurRadius = blurRadius.dp,
                                    colors = FloatingBottomBarDefaults.colors(
                                        containerColor = backgroundColor,
                                        indicatorColor = activeColor,
                                        contentColor = inactiveColor,
                                        activeContentColor = activeColor
                                    )
                                ) {
                                    TAB_ITEMS.forEachIndexed { index, item ->
                                        val isSelected = index == settledIndex

                                        FloatingBottomBarItem(
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                                onTabClicked(index)
                                            },
                                            modifier = Modifier
                                                .then(if (index == 2) Modifier.onLongPress(openImproveSnsTimeline) else Modifier)
                                                .defaultMinSize(minWidth = 76.dp)
                                        ) {
                                            BadgedBox(
                                                badge = {
                                                    if (index == 0 && unreadCount > 0) {
                                                        Badge(containerColor = Color(0xFFFF3B30)) {
                                                            Text(
                                                                if (unreadCount <= 99) unreadCount.toString() else "99+",
                                                                color = Color.White, fontSize = 10.sp
                                                            )
                                                        }
                                                    } else if (index == 1 && contactUnreadCount > 0) {
                                                        Badge(containerColor = Color(0xFFFF3B30)) {
                                                            Text(
                                                                if (contactUnreadCount <= 99) contactUnreadCount.toString() else "99+",
                                                                color = Color.White, fontSize = 10.sp
                                                            )
                                                        }
                                                    } else if (index == 2 && showFinderBadge) {
                                                        if (finderUnreadCount > 0) {
                                                            Badge(containerColor = Color(0xFFFF3B30)) {
                                                                Text(
                                                                    if (finderUnreadCount <= 99) finderUnreadCount.toString() else "99+",
                                                                    color = Color.White, fontSize = 10.sp
                                                                )
                                                            }
                                                        } else if (showFinderDot) {
                                                            Badge(containerColor = Color(0xFFFF3B30))
                                                        }
                                                    }
                                                }
                                            ) {
                                                Crossfade(
                                                    targetState = isSelected,
                                                    animationSpec = tween(200),
                                                    label = "navIconFloating"
                                                ) { selected ->
                                                    Icon(
                                                        imageVector = if (selected) item.filled else item.outlined,
                                                        contentDescription = item.label
                                                    )
                                                }
                                            }
                                            if (!hideLabels) {
                                                Text(
                                                    text = item.label,
                                                    fontSize = 11.sp,
                                                    lineHeight = 14.sp,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Visible
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (useFloating) {
                // In floating mode, hide the original tab bar container so that WeChat's
                // FrostedContentView reads its height as 0 and doesn't draw a frosted grey
                // overlay behind it. Instead, attach the ComposeView directly to the parent
                // FrameLayout as an overlay on top of the content.
                forceHideBottomTab()

                // The pill scales up (press bulge ~1.39x plus velocity overshoot) via a
                // graphicsLayer, so it draws beyond the ComposeView's WRAP_CONTENT bounds.
                // The bottom overdraw lands in the padding/inset gap, but the top overdraw
                // extends above the ComposeView and would be clipped by the Android view
                // hierarchy. Disable child/padding clipping on the parent so it renders.
                viewParent.clipChildren = false
                viewParent.clipToPadding = false
                composeView.clipChildren = false
                composeView.clipToPadding = false

                viewParent.addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM
                    )
                )

                // 主页下拉小程序面板时, 悬浮底栏跟随下滑隐藏。
                // 算法移植自真机验证可用的第三方实现「低栏美化 1.0.22」(dev.floatbar):
                // 不猜微信意图 (v1.44 事件派失败), 也不做绝对几何判断 (v1.39/v1.42 误伤),
                // 而是 200ms 轮询读取**下拉容器 (类名含 pulldown) 子树的相对基线变化**。
                installPullDownHideWatcher(activity, composeView) {
                    selectedPageIndexState.intValue
                }
            } else {
                val bottomTab = findBottomTabView()
                if (bottomTab != null) {
                    bottomTab.removeAllViews()
                    bottomTab.addView(composeView)
                } else {
                    viewParent.addView(
                        composeView,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM
                        )
                    )
                }
            }

          // Suppress FrostedContentView's bottom blur overlay in floating mode.
          //
          // In WeChat 8.0.69, MainUI.q0() (onResume) calls:
          //   frostedContentView.a(true, tabBar.getHeight())
          // synchronously during doOnCreate — before our hookAfter fires and
          // sets the tab bar to GONE. By that point bottomBlurAreaHeight is
          // already set to the real measured height. Worse, a() has a <= 0
          // fallback: if height is 0 it computes dimen.b2*density + nav_bar_height,
          // producing the short frosted-glass strip you see below our bar.
          // Hooking a() and forcing its first arg (frostedEnabled) to false is the
          // only reliable fix regardless of call timing.
          //
          // v1.31 scope guard — 两条防线, 零误伤:
          //   FrostedContentView 也被其他页面使用 (我页卡片背景、主页下拉小程序
          //   面板背景)。v1.3 用 ctx === activity 兜底命中首页毛玻璃条, 但下拉
          //   面板与主页共享同一 activity 实例, 其毛玻璃背景被一并禁用 → 面板
          //   黑屏 (禁用后先显示缓存帧、渲染停更后露出黑底, 即"过段时间变黑")。
          //   v1.4 改用高度参数过滤, 但 Play 版首页毛玻璃条真实高度参数不在预期
          //   区间 → 首页毛玻璃条残留 (双底栏) 且面板动画中间态仍可能被误伤。
          //   弃用 activity/高度参数判断, 改为:
          //   防线1 视图树归属: 只抑制挂在主页内容容器 (viewParent) 树内的实例;
          //         下拉面板是覆盖层, 绝不在 MainTabUI 内容容器树内 → 永不误伤。
          //   防线2 实例名单: doOnCreate 后遍历主页视图树收集 FrostedContentView
          //         实例 (此刻面板尚未创建, 名单只含首页毛玻璃条), a() 调用时实例
          //         在名单内即抑制; 覆盖毛玻璃条挂在内容容器树外的布局差异。
          val homeFrostedInstances = java.util.Collections.newSetFromMap(
              java.util.WeakHashMap<View, Boolean>()
          )
          activity.window.decorView.post {
              fun collectFrosted(v: View) {
                  if (v.javaClass.name.contains("FrostedContentView")) {
                      homeFrostedInstances.add(v)
                  }
                  if (v is ViewGroup) {
                      for (i in 0 until v.childCount) collectFrosted(v.getChildAt(i))
                  }
              }
              collectFrosted(activity.window.decorView)
              WeLogger.i(TAG, "home frosted instances collected: ${homeFrostedInstances.size}")
          }

          "com.tencent.mm.ui.FrostedContentView".toClass().firstMethod {
              parameters { it[0] == bool && it[1] == int }
          }.hookBefore {
              // 实时读开关 (不捕获 doOnCreate 时刻的旧值)
              if (ReplaceNavigationBar.useFloating) {
                  val view = thisObject as? View
                  if (view != null) {
                      var parent: android.view.ViewParent? = view.parent
                      var inHomeContainerTree = false
                      while (parent != null) {
                          if (parent === viewParent) {
                              inHomeContainerTree = true
                              break
                          }
                          parent = parent.parent
                      }
                      if (inHomeContainerTree || view in homeFrostedInstances) {
                          args[0] = false
                      }
                  }
              }
          }
        }

        methodUpdateTabUnread.hookBefore {
            val count = args[0] as Int
            if (count != unreadCountState.intValue) {
                WeLogger.i(TAG, "updateMainTabUnread($count)")
            }
            unreadCountState.intValue = count
            result = null
        }

        methodUpdateFriendTabUnread.hookBefore {
            val count = args[0] as Int
            if (count != finderUnreadCountState.intValue) {
                WeLogger.i(TAG, "updateFriendTabUnread($count)")
            }
            finderUnreadCountState.intValue = count
            result = null
        }

        methodShowFriendPoint.hookBefore {
            val show = args[0] as Boolean
            if (show != showFinderDotState.value) {
                WeLogger.i(TAG, "showFriendPoint($show)")
            }
            showFinderDotState.value = show
            result = null
        }

        methodUpdateContactTabUnread.hookBefore {
            val count = args[0] as Int
            if (count != contactUnreadCountState.intValue) {
                WeLogger.i(TAG, "updateContactTabUnread($count)")
            }
            contactUnreadCountState.intValue = count
            result = null
        }

        WeLogger.i(
            TAG,
            "nav unread hooks installed:" +
                " updateTab=${methodUpdateTabUnread.getDescriptorString()}" +
                " friendTab=${methodUpdateFriendTabUnread.getDescriptorString()}" +
                " showFriendPoint=${methodShowFriendPoint.getDescriptorString()}" +
                " contactTab=${methodUpdateContactTabUnread.getDescriptorString()}"
        )
    }
    /**
     * 悬浮底栏跟随主页下拉小程序面板隐藏。
     *
     * 算法移植自真机验证可用的第三方模块「低栏美化 1.0.22」(`dev.floatbar`)。判据共 4 条,
     * 分两类 —— **这个分层是 v2.00 的关键**: 参考实现把微信从后台卡片划掉后仍然生效, 靠的
     * 就是前两条「不依赖 pulldown 容器」的判据; v1.95~v1.99 只移植了后两条, 所以冷启动
     * (容器搜不到) 时整个功能失效。
     *
     * 容器无关 (J1/J2, 冷启动兜底):
     *  1. **兄弟覆盖**: dock 在父容器里之后的兄弟节点出现 VISIBLE 且高度 ≥ 半屏的视图。
     *  2. **覆盖层快照 diff**: 监视宿主的直接子视图, 基线时不可见、现在 VISIBLE 且高度
     *     ≥ 半屏 = 新叠加的全屏覆盖层 (`alive` 门控排除整页切换)。宿主集合按参考实现
     *     `M0()` 的做法取两层: dock.parent / android.R.id.content / decorView **以及**
     *     它们内部「VISIBLE 且高度 ≥ 半屏」的 ViewGroup (= LauncherUI 根布局) —— 面板
     *     实际挂在后者的子层, 只盯前者看不到。每轮惰性补齐 (冷启动首轮高度还是 0)。
     *
     * 容器相关 (J3/J4, 精度最高):
     *  3. **面板位移**: 递归找类名含 `pulldown` 的 ViewGroup 作锚点, 其子树中高度 ≥ 1/4
     *     屏高的 View 的 `getLocationOnScreen()[1]` 比基线下移超 35% 屏高 → 面板被拉下。
     *     基线取历史最小 top 并按「基线 top < 0」过滤候选 (排除主页会话列表, 防圆角头像
     *     Hook 重排/View 复用污染)。
     *  4. **弹性滚动兜底**: 面板容器 `scrollY > 50dp`。
     *
     * 其他不变量:
     *  - 非首页 tab 一律不隐藏 (先判掉, 与容器是否找到无关)。
     *  - 120ms 轮询读真值, 面板消失/收起下一轮必然看到 → 不存在 v1.44 那种事件丢失导致
     *    底栏永久消失的风险。
     */
    private fun installPullDownHideWatcher(
        activity: Activity,
        dock: View,
        currentTabIndex: () -> Int
    ) {
        val metrics = activity.resources.displayMetrics
        val screenH = metrics.heightPixels
        if (screenH <= 0) return
        val density = metrics.density
        val scrollThresholdPx = (50f * density).toInt()
        // 位移阈值 35% 屏高(真机 screenH=2800 → 980px)。用户要求「触发再调下一些」,
        // 用 v1.97 真机日志(40 次手势)重放确认: 35% 仍是 40/40 全触发的最高档位;
        // 38%/40% 会漏掉 2 次浅拉手势(最大位移仅 984/996px), 45% 漏 5 次。
        // 面板全行程实测 2715px(≈屏高 97%), 980px 相当于拉开面板 36%。
        val shiftThresholdPx = screenH * 35 / 100
        val handler = android.os.Handler(android.os.Looper.getMainLooper())

        var pullDownRef: java.lang.ref.WeakReference<ViewGroup>? = null
        // 每个候选 View 独立维护: 基线 top(收起时的最高位置) / 采样时高度 / 本轮 top / 连续越界次数。
        // v1.95 只有 minTop(全局一张表), 面板内可复用 View 被换到更靠下位置时会带着旧基线,
        // top-base 一上来就越界 → 轻轻一拉就隐藏; 开启圆角头像后头像 Hook 加剧重排, 复现率大幅上升。
        // v1.97: 防复用污染改由「基线 top < 0 的候选才参与判定」承担(真机 panelLike=1/9),
        // 不再用「位移跳变」做重排信号 —— 那会把快速下拉误判为重排并重设基线, 导致快滑不生效。
        val baseTop = java.util.WeakHashMap<View, Int>()
        val baseHeight = java.util.WeakHashMap<View, Int>()
        val curTop = java.util.WeakHashMap<View, Int>()
        val overCount = java.util.WeakHashMap<View, Int>()
        var loggedFound = false
        // 找不到容器时的诊断打点(轮询次数 ≈ 秒数 ×8.3): 9s/18s/36s/72s 各一次。
        val MISSING_LOG_AT = intArrayOf(75, 150, 300, 600)
        var missingLogged = 0
        var loggedNoPanelLike = false
        // 上一次已记日志的容器无关触发原因(去重, 免得 120ms 轮询刷屏)
        var lastLoggedReason = ""

        // ── J1/J2(容器无关判据)所需状态 ──
        // overlayHosts: 覆盖层可能的挂载宿主, 每轮惰性补齐(高度信息要等 layout 完才准)。
        // 参考实现 dev.floatbar 的 M0() 盯的**不是** dock.parent 的直接子层, 而是先在
        // dock.parent 里找出「第一个 VISIBLE 且高度 ≥ 半屏的 ViewGroup」(内容容器 N),
        // 再快照 N 的子视图可见性。冷启动后微信把下拉面板挂进内容容器**内部**, 只盯
        // dock.parent/content/decorView 的直接子层看不到它 —— 这是 v1.99 划掉后台卡片
        // 后 J1/J2 也失效的原因。故这里两个层级都收进来。
        val overlayHosts = LinkedHashSet<ViewGroup>()
        val coverBaseVisible = java.util.WeakHashMap<View, Boolean>()
        val coverBaselineDone = java.util.WeakHashMap<ViewGroup, Boolean>()

        fun isAncestorOf(ancestor: View, target: View): Boolean {
            var p: android.view.ViewParent? = target.parent
            while (p != null) {
                if (p === ancestor) return true
                p = p.parent
            }
            return false
        }

        fun collectOverlayHosts() {
            val dockParent = dock.parent as? ViewGroup
            val roots = listOfNotNull(
                dockParent,
                activity.findViewById<ViewGroup>(android.R.id.content),
                activity.window.decorView as? ViewGroup
            )
            for (root in roots) {
                overlayHosts.add(root)
                // 参考实现 M0() 真正监视的宿主: root 里「VISIBLE 且高度 ≥ 半屏」的 ViewGroup 子节点
                // (= LauncherUI 的根布局)。下拉面板是它的直接子视图, 只看 root 自己的子层看不到。
                for (i in 0 until root.childCount) {
                    val c = root.getChildAt(i)
                    if (c !== dock && c is ViewGroup && c.visibility == View.VISIBLE &&
                        c.height >= screenH / 2 && !isAncestorOf(c, dock)
                    ) {
                        overlayHosts.add(c)
                    }
                }
            }
        }

        var pollCount = 0
        var hidden = false

        // 深度上限 24: v1.98 用 12, 真机冷启动(任务卡片划掉后重开)时会搜不到容器。
        fun findPullDown(v: View, depth: Int): ViewGroup? {
            if (depth > 24 || v !is ViewGroup) return null
            if (v.javaClass.name.lowercase().contains("pulldown") && v.childCount > 0) return v
            for (i in 0 until v.childCount) {
                findPullDown(v.getChildAt(i), depth + 1)?.let { return it }
            }
            return null
        }

        // 诊断用: 概述一棵窗口树(节点数/最大深度/pulldown|bounce 类名/高视图屏幕坐标)。
        // 只在「找不到容器」时调用, 正常路径零开销。
        fun describeTree(root: View?): String {
            if (root == null) return "null"
            var nodes = 0
            var maxDepth = 0
            val hits = LinkedHashSet<String>()
            val tall = ArrayList<String>(4)
            val loc = IntArray(2)
            fun walk(v: View, d: Int) {
                nodes++
                if (d > maxDepth) maxDepth = d
                val name = v.javaClass.name
                val lower = name.lowercase()
                if (lower.contains("pulldown") || lower.contains("bounce")) {
                    hits.add("$name(d=$d,ch=${(v as? ViewGroup)?.childCount ?: 0})")
                }
                if (v.height >= screenH / 4 && tall.size < 4) {
                    v.getLocationOnScreen(loc)
                    tall.add("${v.javaClass.simpleName}@y${loc[1]}h${v.height}")
                }
                if (v is ViewGroup && d < 32) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i), d + 1)
                }
            }
            walk(root, 0)
            return "${root.javaClass.simpleName} nodes=$nodes depth=$maxDepth " +
                "pull=[${hits.joinToString()}] tall=[${tall.joinToString()}]"
        }

        fun collectCandidates(v: View, depth: Int, out: MutableList<View>) {
            if (depth > 4) return
            if (v.visibility == View.VISIBLE && v.isShown && v.height >= screenH / 4) out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) collectCandidates(v.getChildAt(i), depth + 1, out)
            }
        }

        // 隐藏 190ms / 恢复 260ms 有意不对称: 用户要求「往下隐藏的速度再稍微快一点点」。
        // 隐藏是跟手动作(手指还在拉), 快一点才跟得上; 恢复是自动回弹, 保持 260ms 更从容。
        fun applyHidden(hide: Boolean) {
            if (hide == hidden) return
            hidden = hide
            dock.animate().cancel()
            if (hide) {
                val h = if (dock.height > 0) dock.height else (96f * density).toInt()
                val dy = h + 24f * density
                dock.animate()
                    .translationY(dy)
                    .alpha(0f)
                    .setDuration(190)
                    .withEndAction { if (hidden) dock.visibility = View.INVISIBLE }
                    .start()
            } else {
                dock.visibility = View.VISIBLE
                dock.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(260)
                    .start()
            }
            WeLogger.i(TAG, "floating dock ${if (hide) "hidden" else "restored"} (pull-down watcher)")
        }

        val poll = object : Runnable {
            override fun run() {
                if (activity.isFinishing || activity.isDestroyed) return
                runCatching {
                    pollCount++
                    // 非首页 tab → 永不隐藏(与容器是否找到无关, 先判掉)
                    if (currentTabIndex() != 0) {
                        applyHidden(false)
                        return@runCatching
                    }

                    var panel = pullDownRef?.get()
                    if (panel == null || !panel.isAttachedToWindow) {
                        // 每轮都重找: 冷启动(划掉任务卡片杀进程)后微信尚未 inflate 下拉面板容器,
                        // 稍后才出现 —— 找到即接管精确判据(J3/J4)。
                        panel = findPullDown(dock.rootView, 0)
                            ?: findPullDown(activity.window.decorView, 0)
                            ?: overlayHosts.asSequence()
                                .mapNotNull { findPullDown(it, 0) }
                                .firstOrNull()
                        pullDownRef = panel?.let { java.lang.ref.WeakReference(it) }
                        if (panel != null && !loggedFound) {
                            loggedFound = true
                            WeLogger.i(
                                TAG,
                                "pull-down container found: ${panel.javaClass.name} children=${panel.childCount}"
                            )
                        }
                    }

                    // 诊断: 容器长时间缺席时在 ≈9/18/36/72s 各打一次两棵树概况(不再影响是否隐藏)
                    if (panel == null && missingLogged < MISSING_LOG_AT.size &&
                        pollCount >= MISSING_LOG_AT[missingLogged]
                    ) {
                        missingLogged++
                        WeLogger.i(
                            TAG,
                            "pull-down container NOT found (#$missingLogged @poll=$pollCount)" +
                                "; dockRoot: ${describeTree(dock.rootView)}" +
                                "; decor: ${describeTree(activity.window.decorView)}"
                        )
                    }

                    // ── 容器无关判据(J1/J2): 参考实现「低栏美化」共 4 条判据, 只有 J3/J4 依赖
                    //    pulldown 容器; 它划掉后台卡片后仍生效, 靠的就是 J1/J2 兜底。
                    //    v1.95~v1.98 只移植了 J3/J4, 故容器缺席时功能整体失效 —— 这是本轮真根因。
                    var shouldHide = false
                    var hideReason = ""

                    // 每轮惰性补齐宿主集合(冷启动时首轮高度多为 0, 内容容器要等 layout 完才认得出)
                    collectOverlayHosts()

                    // J1 兄弟覆盖: dock 之后的兄弟里出现 VISIBLE 且高度 ≥ 半屏的视图 = 有覆盖层压上来
                    val dockParent = dock.parent as? ViewGroup
                    if (dockParent != null) {
                        val idx = dockParent.indexOfChild(dock)
                        if (idx >= 0) {
                            for (i in idx + 1 until dockParent.childCount) {
                                val sib = dockParent.getChildAt(i) ?: continue
                                if (sib.visibility == View.VISIBLE && sib.height >= screenH / 2) {
                                    shouldHide = true
                                    hideReason = "sibling=${sib.javaClass.simpleName}"
                                    break
                                }
                            }
                        }
                    }

                    // J2 覆盖层快照 diff: 每个宿主的直接子视图中, 基线时不可见、现在 VISIBLE 且高度
                    //    ≥ 半屏的(且不包含 dock 自身的)视图 = 新出现的全屏覆盖层。
                    //    alive 门控: 该宿主基线可见项至少还有一个可见, 否则说明是整页切换而非叠加覆盖。
                    if (!shouldHide) {
                        for (host in overlayHosts) {
                            if (!host.isAttachedToWindow) continue
                            if (coverBaselineDone[host] != true) {
                                coverBaselineDone[host] = true
                                for (i in 0 until host.childCount) {
                                    val c = host.getChildAt(i) ?: continue
                                    coverBaseVisible[c] = c.visibility == View.VISIBLE
                                }
                                continue
                            }
                            var alive = false
                            var newCover: View? = null
                            for (i in 0 until host.childCount) {
                                val c = host.getChildAt(i) ?: continue
                                val wasVisible = coverBaseVisible[c]
                                if (wasVisible == true && c.visibility == View.VISIBLE) alive = true
                                if (wasVisible != true && c.visibility == View.VISIBLE &&
                                    c.height >= screenH / 2 && c !== dock && !isAncestorOf(c, dock)
                                ) {
                                    newCover = c
                                }
                            }
                            if (newCover != null && alive) {
                                shouldHide = true
                                hideReason = "overlay=${newCover.javaClass.simpleName}@${host.javaClass.simpleName}"
                                break
                            }
                        }
                    }

                    // ── 容器相关判据(J3/J4): 容器找到后才可用, 精度最高
                    if (!shouldHide && panel != null && panel.scrollY > scrollThresholdPx) {
                        shouldHide = true
                        hideReason = "bounceScrollY=${panel.scrollY}"
                    }

                    if (!shouldHide && panel != null) {
                        val candidates = ArrayList<View>(8)
                        collectCandidates(panel, 0, candidates)
                        val loc = IntArray(2)

                        // 第一遍: 采样 + 维护每个候选的基线。
                        // 只在「首次见到 / 高度变化(重排或 View 复用) / 出现更高位置」时重设基线。
                        // ⚠️ v1.96 曾额外把「位移跳变 > 1/4 屏高」当作重排信号重设基线 —— 那正是
                        // 「快速下拉不生效」的根因: 快速下拉单次采样位移轻易超过 1/4 屏高, 基线被
                        // 重设到已下拉的位置使 shift 归零, 面板随后停在展开位不再移动, 本次手势
                        // 再也无法越界。防 View 复用污染已由第二遍的 panelLike 过滤承担, 故移除。
                        for (c in candidates) {
                            c.getLocationOnScreen(loc)
                            val top = loc[1]
                            val h = c.height
                            curTop[c] = top
                            val base = baseTop[c]
                            if (base == null || baseHeight[c] != h || top < base) {
                                baseTop[c] = top
                                baseHeight[c] = h
                                overCount[c] = 0
                            }
                        }

                        // 第二遍: 只用「收起时位于视口上方」(基线 top < 0) 的候选判定 —— 这是下拉面板的
                        // 定义特征。主页会话列表基线 top >= 0 被排除, 于是「圆角头像」Hook 每次加载头像
                        // 引起的列表重排/View 复用不会污染判定(真机实测 panelLike=1/9, 过滤器有效)。
                        // 一个都没有时不做几何判定(宁可不隐藏, 也不拿会话列表冒误触发风险)。
                        val panelLike = candidates.filter { (baseTop[it] ?: 0) < 0 }
                        if (panelLike.isEmpty() && !loggedNoPanelLike) {
                            loggedNoPanelLike = true
                            WeLogger.i(
                                TAG,
                                "no panel-like candidate (all baselines >= 0); geometry judge idle, candidates=${candidates.size}"
                            )
                        }

                        for (c in panelLike) {
                            val top = curTop[c] ?: continue
                            val base = baseTop[c] ?: continue
                            if (top - base <= shiftThresholdPx) {
                                overCount[c] = 0
                                continue
                            }
                            // 连续 2 次采样越界(轮询 120ms → ≈240ms)才认, 过滤单帧抖动。
                            // v1.96 要求 3 次 @200ms = 600ms, 快速手势根本凑不够帧数。
                            val n = (overCount[c] ?: 0) + 1
                            overCount[c] = n
                            if (n >= 2) {
                                shouldHide = true
                                // 诊断: 记录触发时真实几何, 手感不对时据此调阈值(别再靠猜)。
                                // D 级：一天能打 500+ 条（每次下拉手势一条），默认不落盘；
                                // 要调手感/阈值时先开「详细日志」再复现。
                                WeLogger.d(
                                    TAG,
                                    "pull-down hide trigger: top=$top base=$base shift=${top - base} thr=$shiftThresholdPx screenH=$screenH panelLike=${panelLike.size}/${candidates.size}"
                                )
                                break
                            }
                        }
                    }

                    // 诊断: 容器无关判据(J1/J2)触发时也留一条日志, 否则「容器没找到但隐藏生效」
                    // 这条路径在日志里完全不可见, 下一轮排查又得再发一版加日志。
                    if (shouldHide && hideReason.isNotEmpty() && hideReason != lastLoggedReason) {
                        lastLoggedReason = hideReason
                        WeLogger.i(
                            TAG,
                            "pull-down hide trigger (container-free): $hideReason" +
                                "; panel=${if (panel == null) "null" else panel.javaClass.simpleName}" +
                                "; hosts=${overlayHosts.size} screenH=$screenH"
                        )
                    }
                    if (!shouldHide) lastLoggedReason = ""

                    applyHidden(shouldHide)
                }
                handler.postDelayed(this, 120)
            }
        }
        handler.postDelayed(poll, 600)
    }

    private val unreadCountState = mutableIntStateOf(0)
    private val finderUnreadCountState = mutableIntStateOf(0)
    private val showFinderDotState = mutableStateOf(false)
    private val contactUnreadCountState = mutableIntStateOf(0)

    /**
     * Non-consuming long-press modifier. Fires [block] when the pointer is held down long enough,
     * but does **not** consume the down/up events, so the item's own tap ripple and onClick still work.
     */
    private fun Modifier.onLongPress(block: () -> Unit): Modifier = pointerInput(block) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            block()
        }
    }

    private fun lerpColor(start: Color, stop: Color, fraction: Float): Color {
        val f = fraction.coerceIn(0f, 1f)
        return Color(
            red = start.red + (stop.red - start.red) * f,
            green = start.green + (stop.green - start.green) * f,
            blue = start.blue + (stop.blue - start.blue) * f,
            alpha = start.alpha + (stop.alpha - start.alpha) * f
        )
    }

    override fun onClick(context: ComponentActivity) {
        showComposeDialog(context) {
            var useFloatingInput by remember { mutableStateOf(useFloating) }
            var useBackdropInput by remember { mutableStateOf(useBackdrop) }
            var animatePageChangeInput by remember { mutableStateOf(animatePageChange) }
            var showFinderBadgeInput by remember { mutableStateOf(showFinderBadge) }
            var hideLabelsInput by remember { mutableStateOf(hideLabels) }
            var blurRadiusInput by remember { mutableFloatStateOf(blurRadius.toFloat()) }

            AlertDialogContent(
                title = { Text("美化首页底部导航栏") },
                text = {
                    DefaultColumn {
                        ListItem(
                            colors = dialogListItemColors(),
                            trailingContent = {
                                Switch(
                                    animatePageChangeInput,
                                    { animatePageChangeInput = it }, colors = dialogSwitchColors())
                            },
                            supportingContent = { Text("点击标签时滑动切换页面, 而非直接跳转") },
                            headlineContent = { Text("启用页面切换动画") },
                        )
                        ListItem(
                            colors = dialogListItemColors(),
                        modifier = Modifier.height(48.dp),
                        trailingContent = {
                                Switch(
                                    useFloatingInput,
                                    { useFloatingInput = it }, colors = dialogSwitchColors())
                            },
                            headlineContent = { Text("使用悬浮底栏") },
                        )
                        ListItem(
                            colors = dialogListItemColors(),
                        trailingContent = {
                                Switch(
                                    useBackdropInput,
                                    { useBackdropInput = it }, colors = dialogSwitchColors())
                            },
                            supportingContent = { Text("需启用「使用悬浮底栏」") },
                            headlineContent = { Text("启用液态玻璃效果") },
                        )
                        if (useBackdropInput) {
                            ListItem(
                                colors = dialogListItemColors(),
                            supportingContent = {
                                    Slider(
                                        value = blurRadiusInput,
                                        onValueChange = { blurRadiusInput = it },
                                        valueRange = MIN_BLUR_RADIUS.toFloat()..MAX_BLUR_RADIUS.toFloat(),
                                        steps = MAX_BLUR_RADIUS - MIN_BLUR_RADIUS - 1
                                    , colors = dialogSliderColors())
                                },
                                headlineContent = {
                                    val r = blurRadiusInput.roundToInt()
                                    Text(if (r <= 0) "模糊半径: 关闭 (完全透明)" else "模糊半径: $r")
                                },
                            )
                        }
                        ListItem(
                            colors = dialogListItemColors(),
                        trailingContent = {
                                Switch(
                                    hideLabelsInput,
                                    { hideLabelsInput = it }, colors = dialogSwitchColors())
                            },
                            supportingContent = { Text("需启用「使用悬浮底栏」") },
                            headlineContent = { Text("隐藏标签文本") },
                        )
                        ListItem(
                            colors = dialogListItemColors(),
                            leadingContent = null,
                            trailingContent = {
                                Switch(
                                    showFinderBadgeInput,
                                    { showFinderBadgeInput = it }, colors = dialogSwitchColors())
                            },
                            supportingContent = { Text("包含朋友圈新通知数量等") },
                            headlineContent = { Text("显示「发现」标签角标") },
                        )
                    }
                },
                dismissButton = { TextButton(onDismiss) { Text("取消") } },
                confirmButton = {
                    Button(onClick = {
                        useFloating = useFloatingInput
                        useBackdrop = useBackdropInput
                        animatePageChange = animatePageChangeInput
                        hideLabels = hideLabelsInput
                        showFinderBadge = showFinderBadgeInput
                        blurRadius = blurRadiusInput.roundToInt()
                        onDismiss()
                    }) { Text("确定") }
                }
            )
        }
    }

    private val methodUpdateTabUnread by dexMethod {
        matcher {
            declaredClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
            usingEqStrings("MicroMsg.LauncherUITabView", "updateMainTabUnread %d")
        }
    }

    private val methodUpdateFriendTabUnread by dexMethod {
        matcher {
            declaredClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
            usingEqStrings("[updateFriendTabUnread] unread : ")
        }
    }

    private val methodShowFriendPoint by dexMethod {
        matcher {
            declaredClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
            usingEqStrings("[showFriendPoint] show : ")
        }
    }

    private val methodUpdateContactTabUnread by dexMethod {
        matcher {
            declaredClass = "com.tencent.mm.ui.LauncherUIBottomTabView"
            usingEqStrings("[updateContactTabUnread] unread : ")
        }
    }
}
