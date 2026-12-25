package com.nira.livewallpaper.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.nira.livewallpaper.R
import kotlin.math.abs

/**
 * 5-Category Navigation & Swipe Conflict-Guard Controller (Queue 7A • V3.6.3 / VC 34).
 *
 * Categories:
 *   0 = Store        (Sub-tabs: 4-in-1 Themes / Wallpaper / Icon Pack / Mini Companions)
 *   1 = Library      (Sub-tabs: All / Theme Sets / Custom Photos / Videos / Custom Icons / Companions)
 *   2 = Studio Hub   (Center elevated '+' button)
 *   3 = Profile      (Account / Entitlements / Feedback Box / Dual-Blackbox V2)
 *   4 = Settings     (Display & FPS / Language & 233 Cities / Companion & Storage / OTA)
 *
 * Touch-Slop & Horizontal Conflict Guard:
 *   - Pure-JVM testable decision engine (`evaluateSwipeTransition`).
 *   - Inspects descendant views at `(downX, downY)` and immediately yields whenever the touch lands on
 *     a `SeekBar`, `HorizontalScrollView`, `EditText`, `Switch`, `TAG_NO_SWIPE_INTERCEPT`, or any child
 *     that reports `canScrollHorizontally(direction)`.
 */
object NavFiveCategoryController {
    const val CAT_STORE = 0
    const val CAT_LIBRARY = 1
    const val CAT_STUDIO = 2
    const val CAT_PROFILE = 3
    const val CAT_SETTINGS = 4
    const val CATEGORY_COUNT = 5

    // Store Sub-Tabs (4)
    const val STORE_SUB_THEMES = 0
    const val STORE_SUB_WALLPAPER = 1
    const val STORE_SUB_ICONS = 2
    const val STORE_SUB_COMPANIONS = 3
    const val STORE_SUB_COUNT = 4

    // Library / Custom Vault Sub-Tabs (6)
    const val LIB_SUB_ALL = 0
    const val LIB_SUB_THEMES = 1
    const val LIB_SUB_PHOTOS = 2
    const val LIB_SUB_VIDEOS = 3
    const val LIB_SUB_ICONS = 4
    const val LIB_SUB_COMPANIONS = 5
    const val LIB_SUB_COUNT = 6

    const val HORIZONTAL_BIAS_RATIO = 1.40f
    const val COMMIT_WIDTH_FRACTION = 0.20f

    const val REASON_SWITCHED = "SWITCHED"
    const val REASON_BLOCKED_OVERLAY = "BLOCKED_OVERLAY"
    const val REASON_BLOCKED_CHILD_SCROLL = "BLOCKED_CHILD_SCROLL"
    const val REASON_BLOCKED_SLIDER = "BLOCKED_SLIDER"
    const val REASON_BELOW_SLOP = "BELOW_SLOP"
    const val REASON_VERTICAL_SCROLL = "VERTICAL_SCROLL"
    const val REASON_BELOW_COMMIT = "BELOW_COMMIT"
    const val REASON_AT_BOUNDARY = "AT_BOUNDARY"

    data class SwipeDecision(
        val shouldSwitch: Boolean,
        val targetCategory: Int,
        val reason: String
    )

    fun clampCategory(categoryIdx: Int): Int {
        return categoryIdx.coerceIn(CAT_STORE, CAT_SETTINGS)
    }

    fun clampStoreSubTab(subIdx: Int): Int {
        return subIdx.coerceIn(STORE_SUB_THEMES, STORE_SUB_COMPANIONS)
    }

    fun clampLibrarySubTab(subIdx: Int): Int {
        return subIdx.coerceIn(LIB_SUB_ALL, LIB_SUB_COMPANIONS)
    }

    /**
     * Pure-JVM deterministic swipe decision engine used by both the runtime
     * `SwipeConflictGuardFrameLayout` and `Queue7AUxTest`.
     */
    fun evaluateSwipeTransition(
        dxPx: Float,
        dyPx: Float,
        touchSlopPx: Float,
        containerWidthPx: Int,
        currentCategory: Int,
        blockedByOverlayOrStage: Boolean,
        childCanScrollHorizontally: Boolean,
        touchedInteractiveSlider: Boolean,
        minCommitPx: Float = 72f
    ): SwipeDecision {
        val safeCur = clampCategory(currentCategory)
        if (blockedByOverlayOrStage) {
            return SwipeDecision(false, safeCur, REASON_BLOCKED_OVERLAY)
        }
        if (touchedInteractiveSlider) {
            return SwipeDecision(false, safeCur, REASON_BLOCKED_SLIDER)
        }
        if (childCanScrollHorizontally) {
            return SwipeDecision(false, safeCur, REASON_BLOCKED_CHILD_SCROLL)
        }
        val absDx = abs(dxPx)
        val absDy = abs(dyPx)
        val effectiveSlop = touchSlopPx.coerceAtLeast(8f)
        if (absDx < effectiveSlop) {
            return SwipeDecision(false, safeCur, REASON_BELOW_SLOP)
        }
        if (absDx < absDy * HORIZONTAL_BIAS_RATIO) {
            return SwipeDecision(false, safeCur, REASON_VERTICAL_SCROLL)
        }
        val widthCommit = (containerWidthPx.coerceAtLeast(1).toFloat() * COMMIT_WIDTH_FRACTION)
        val commitThreshold = if (widthCommit < minCommitPx) widthCommit else minCommitPx
        if (absDx < commitThreshold.coerceAtLeast(effectiveSlop)) {
            return SwipeDecision(false, safeCur, REASON_BELOW_COMMIT)
        }
        // Swipe left (dx < 0) advances to next category; swipe right (dx > 0) moves to previous category.
        val delta = if (dxPx < 0f) 1 else -1
        val nextCat = clampCategory(safeCur + delta)
        if (nextCat == safeCur) {
            return SwipeDecision(false, safeCur, REASON_AT_BOUNDARY)
        }
        return SwipeDecision(true, nextCat, REASON_SWITCHED)
    }

    /**
     * Pure Android Framework FrameLayout with Touch-Slop & Horizontal Scroll/Slider Conflict Guard.
     */
    class SwipeConflictGuardFrameLayout(context: Context) : FrameLayout(context) {
        private val slopPx: Float = ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(12f)
        private val minCommitPx: Float = DesignSystemV2Tokens.dp(context, 72).toFloat()

        var isSwipeEnabledProvider: () -> Boolean = { true }
        var currentCategoryProvider: () -> Int = { CAT_STORE }
        var onSwipeToCategory: ((Int) -> Unit)? = null

        private var downX = 0f
        private var downY = 0f
        private var trackingSwipe = false
        private var blockedForGesture = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (!isSwipeEnabledProvider()) {
                trackingSwipe = false
                blockedForGesture = true
                return false
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    trackingSwipe = false
                    blockedForGesture = hasProtectedInteractiveChildAt(this, ev.x, ev.y)
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (blockedForGesture) return false
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    val absDx = abs(dx)
                    val absDy = abs(dy)
                    if (absDy > slopPx && absDy >= absDx) {
                        blockedForGesture = true
                        return false
                    }
                    if (absDx > slopPx && absDx >= absDy * HORIZONTAL_BIAS_RATIO) {
                        val scrollDir = if (dx < 0f) 1 else -1
                        if (hasHorizontalScrollableChildAt(this, downX, downY, scrollDir)) {
                            blockedForGesture = true
                            return false
                        }
                        trackingSwipe = true
                        return true
                    }
                    return false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    trackingSwipe = false
                    blockedForGesture = false
                    return false
                }
                else -> return false
            }
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (!trackingSwipe || blockedForGesture) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> return true
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    val curCat = currentCategoryProvider()
                    val decision = evaluateSwipeTransition(
                        dxPx = dx,
                        dyPx = dy,
                        touchSlopPx = slopPx,
                        containerWidthPx = getWidth(),
                        currentCategory = curCat,
                        blockedByOverlayOrStage = !isSwipeEnabledProvider(),
                        childCanScrollHorizontally = false,
                        touchedInteractiveSlider = false,
                        minCommitPx = minCommitPx
                    )
                    trackingSwipe = false
                    blockedForGesture = false
                    if (decision.shouldSwitch) {
                        onSwipeToCategory?.invoke(decision.targetCategory)
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    trackingSwipe = false
                    blockedForGesture = false
                    return true
                }
                else -> return false
            }
        }

        private fun hasProtectedInteractiveChildAt(parentGroup: ViewGroup, localX: Float, localY: Float): Boolean {
            val childCount = parentGroup.childCount
            for (i in childCount - 1 downTo 0) {
                val child = parentGroup.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue
                val shiftedX = localX + parentGroup.scrollX - child.left
                val shiftedY = localY + parentGroup.scrollY - child.top
                if (shiftedX < 0f || shiftedY < 0f || shiftedX > child.width || shiftedY > child.height) {
                    continue
                }
                if (child is SeekBar || child is HorizontalScrollView || child is EditText || child is Switch) {
                    return true
                }
                if (child.tag == DesignSystemV2Tokens.TAG_NO_SWIPE_INTERCEPT) {
                    return true
                }
                if (child is ViewGroup && hasProtectedInteractiveChildAt(child, shiftedX, shiftedY)) {
                    return true
                }
            }
            return false
        }

        private fun hasHorizontalScrollableChildAt(
            parentGroup: ViewGroup,
            localX: Float,
            localY: Float,
            direction: Int
        ): Boolean {
            val childCount = parentGroup.childCount
            for (i in childCount - 1 downTo 0) {
                val child = parentGroup.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue
                val shiftedX = localX + parentGroup.scrollX - child.left
                val shiftedY = localY + parentGroup.scrollY - child.top
                if (shiftedX < 0f || shiftedY < 0f || shiftedX > child.width || shiftedY > child.height) {
                    continue
                }
                if (child.canScrollHorizontally(direction) || child.tag == DesignSystemV2Tokens.TAG_NO_SWIPE_INTERCEPT) {
                    return true
                }
                if (child is ViewGroup && hasHorizontalScrollableChildAt(child, shiftedX, shiftedY, direction)) {
                    return true
                }
            }
            return false
        }
    }

    class BottomBarHandles(
        val barContainer: LinearLayout,
        private val updateSelectionAction: (activeCategory: Int, isLiveStageMode: Boolean) -> Unit
    ) {
        fun updateSelection(activeCategory: Int, isLiveStageMode: Boolean = false) {
            updateSelectionAction(activeCategory, isLiveStageMode)
        }
    }

    /**
     * Builds the Design System V2 Floating Glass 5-Category Bottom Bar with Dual-State icons
     * and an elevated center '+' Studio Hub action button.
     */
    fun buildFloatingGlassBottomBar(
        context: Context,
        onCategorySelected: (Int) -> Unit
    ): BottomBarHandles {
        val outer = LinearLayout(context)
        outer.orientation = LinearLayout.HORIZONTAL
        outer.gravity = Gravity.CENTER_VERTICAL
        outer.background = DesignSystemV2Tokens.makeFloatingGlassBarBg(context)
        val padH = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_DP)
        val padV = DesignSystemV2Tokens.dp(context, 6)
        outer.setPadding(padH, padV, padH, padV)
        outer.elevation = DesignSystemV2Tokens.dp(context, 10).toFloat()

        val barLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        barLp.leftMargin = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_5_DP)
        barLp.rightMargin = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_5_DP)
        barLp.bottomMargin = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_DP)
        outer.layoutParams = barLp

        val items = listOf(
            Triple(CAT_STORE, R.string.q7_nav_store, DesignSystemV2Tokens.NavGlyph.STORE),
            Triple(CAT_LIBRARY, R.string.q7_nav_library, DesignSystemV2Tokens.NavGlyph.LIBRARY),
            Triple(CAT_STUDIO, R.string.q7_nav_studio, DesignSystemV2Tokens.NavGlyph.STUDIO_PLUS),
            Triple(CAT_PROFILE, R.string.q7_nav_profile, DesignSystemV2Tokens.NavGlyph.PROFILE),
            Triple(CAT_SETTINGS, R.string.q7_nav_settings, DesignSystemV2Tokens.NavGlyph.SETTINGS)
        )

        val itemContainers = ArrayList<LinearLayout>(CATEGORY_COUNT)
        val iconViews = ArrayList<DesignSystemV2Tokens.DualStateNavIconView>(CATEGORY_COUNT)
        val labelViews = ArrayList<TextView>(CATEGORY_COUNT)
        val studioPillHolder = arrayOfNulls<FrameLayout>(1)

        for ((catIdx, labelResId, glyph) in items) {
            val isCenterStudio = (catIdx == CAT_STUDIO)
            val slot = LinearLayout(context)
            slot.orientation = LinearLayout.VERTICAL
            slot.gravity = Gravity.CENTER
            slot.minimumHeight = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.TOUCH_TARGET_MIN_DP)
            slot.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            slot.setPadding(
                DesignSystemV2Tokens.dp(context, 2),
                DesignSystemV2Tokens.dp(context, 3),
                DesignSystemV2Tokens.dp(context, 2),
                DesignSystemV2Tokens.dp(context, 3)
            )
            slot.setOnClickListener { onCategorySelected(catIdx) }

            val iconView = DesignSystemV2Tokens.DualStateNavIconView(context, glyph)
            val iconSize = DesignSystemV2Tokens.dp(context, if (isCenterStudio) 22 else 20)
            if (isCenterStudio) {
                val pill = FrameLayout(context)
                val pillSize = DesignSystemV2Tokens.dp(context, 38)
                pill.layoutParams = LinearLayout.LayoutParams(pillSize, pillSize)
                pill.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = context,
                    fillArgb = DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                    borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                    radiusDp = 19,
                    strokeDp = 1
                )
                val iconLp = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                iconView.layoutParams = iconLp
                pill.addView(iconView)
                slot.addView(pill)
                studioPillHolder[0] = pill
            } else {
                iconView.layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                slot.addView(iconView)
            }

            val labelTv = TextView(context)
            labelTv.text = context.getString(labelResId)
            labelTv.textSize = 9.5f
            labelTv.isSingleLine = true
            labelTv.gravity = Gravity.CENTER
            labelTv.setTextColor(DesignSystemV2Tokens.COLOR_TEXT_SECONDARY)
            labelTv.setPadding(0, DesignSystemV2Tokens.dp(context, 2), 0, 0)
            slot.addView(labelTv)

            itemContainers.add(slot)
            iconViews.add(iconView)
            labelViews.add(labelTv)
            outer.addView(slot)
        }

        val updater: (Int, Boolean) -> Unit = { activeCat: Int, isLiveStageMode: Boolean ->
            val safeActive = clampCategory(activeCat)
            for (i in 0 until CATEGORY_COUNT) {
                val active = (!isLiveStageMode && i == safeActive)
                val isCenter = (i == CAT_STUDIO)
                iconViews[i].setActiveState(active)
                labelViews[i].setTextColor(
                    if (active) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_TEXT_SECONDARY
                )
                labelViews[i].typeface = Typeface.create(
                    Typeface.SANS_SERIF,
                    if (active) Typeface.BOLD else Typeface.NORMAL
                )
                if (isCenter) {
                    studioPillHolder[0]?.background = DesignSystemV2Tokens.makeRoundedSurface(
                        context = context,
                        fillArgb = if (active) DesignSystemV2Tokens.COLOR_ACCENT_CYAN else DesignSystemV2Tokens.COLOR_SURFACE_ELEVATED,
                        borderArgb = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
                        radiusDp = 19,
                        strokeDp = 1
                    )
                } else {
                    itemContainers[i].background = if (active) {
                        DesignSystemV2Tokens.makeRoundedSurface(
                            context = context,
                            fillArgb = 0x244CE0FF,
                            borderArgb = 0x554CE0FF,
                            radiusDp = 14,
                            strokeDp = 1
                        )
                    } else {
                        null
                    }
                }
            }
        }
        updater(CAT_STORE, false)
        return BottomBarHandles(outer, updater)
    }

    class SubTabStripHandles(
        val stripScrollView: HorizontalScrollView,
        private val updateSelectedAction: (Int) -> Unit
    ) {
        fun setSelectedIndex(index: Int) {
            updateSelectedAction(index)
        }
    }

    /**
     * Synchronized Horizontal Sub-Tab Strip explicitly tagged with `TAG_NO_SWIPE_INTERCEPT`
     * so scrolling horizontally across sub-tab chips never triggers category swipe.
     */
    fun buildSubTabStrip(
        context: Context,
        labels: List<String>,
        initialIndex: Int = 0,
        accentArgb: Int = DesignSystemV2Tokens.COLOR_ACCENT_CYAN,
        onSubTabSelected: (Int) -> Unit
    ): SubTabStripHandles {
        val hScroll = HorizontalScrollView(context)
        hScroll.isHorizontalScrollBarEnabled = false
        hScroll.tag = DesignSystemV2Tokens.TAG_NO_SWIPE_INTERCEPT
        val scrollLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        scrollLp.bottomMargin = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_5_DP)
        hScroll.layoutParams = scrollLp

        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val buttons = ArrayList<Button>(labels.size)

        for ((idx, lbl) in labels.withIndex()) {
            val btn = Button(context)
            btn.text = lbl
            btn.isAllCaps = false
            btn.isSingleLine = true
            btn.textSize = 11.5f
            val btnLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                DesignSystemV2Tokens.dp(context, 36)
            )
            if (idx < labels.size - 1) {
                btnLp.marginEnd = DesignSystemV2Tokens.dp(context, DesignSystemV2Tokens.GRID_1_DP)
            }
            btn.layoutParams = btnLp
            btn.setPadding(
                DesignSystemV2Tokens.dp(context, 14),
                0,
                DesignSystemV2Tokens.dp(context, 14),
                0
            )
            btn.setOnClickListener { onSubTabSelected(idx) }
            buttons.add(btn)
            row.addView(btn)
        }
        hScroll.addView(row)

        val updateSelection: (Int) -> Unit = { selectedIdx: Int ->
            val safeIdx = if (buttons.isEmpty()) 0 else selectedIdx.coerceIn(0, buttons.size - 1)
            for (i in buttons.indices) {
                val sel = (i == safeIdx)
                val b = buttons[i]
                b.setTextColor(
                    if (sel) DesignSystemV2Tokens.COLOR_TEXT_ON_ACCENT else DesignSystemV2Tokens.COLOR_TEXT_PRIMARY
                )
                b.typeface = Typeface.create(
                    Typeface.SANS_SERIF,
                    if (sel) Typeface.BOLD else Typeface.NORMAL
                )
                b.background = DesignSystemV2Tokens.makeRoundedSurface(
                    context = context,
                    fillArgb = if (sel) accentArgb else DesignSystemV2Tokens.COLOR_SURFACE_1,
                    borderArgb = if (sel) accentArgb else DesignSystemV2Tokens.COLOR_BORDER_SUBTLE,
                    radiusDp = 18,
                    strokeDp = 1
                )
            }
        }
        updateSelection(initialIndex)
        return SubTabStripHandles(hScroll, updateSelection)
    }
}
// EOF_VERIFIED: NavFiveCategoryController.kt
