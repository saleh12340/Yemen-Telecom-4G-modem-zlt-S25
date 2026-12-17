package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object RouterTabUiHelpers {

    val COLOR_WHITE = Color.parseColor("#FFFFFF")
    val COLOR_BG = Color.parseColor("#F8FAFC")
    val COLOR_CHIP = Color.parseColor("#F1F5F9")
    val COLOR_PRIMARY = Color.parseColor("#0052CC")
    val COLOR_PRIMARY_SOFT = Color.parseColor("#E8F0FE")
    val COLOR_DARK = Color.parseColor("#0F172A")
    val COLOR_MUTED = Color.parseColor("#475569")
    val COLOR_BORDER = Color.parseColor("#CBD5E1")
    val COLOR_DIVIDER = Color.parseColor("#D8E2EF")
    val COLOR_SUCCESS = Color.parseColor("#047857")
    val COLOR_SUCCESS_SOFT = Color.parseColor("#ECFDF5")
    val COLOR_WARN = Color.parseColor("#B45309")
    val COLOR_WARN_SOFT = Color.parseColor("#FFFBEB")

    fun dp(ctx: Context, value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            ctx.resources.displayMetrics
        ).toInt()
    }

    fun makeCard(ctx: Context): LinearLayout {
        val padH = dp(ctx, 14)
        val padV = dp(ctx, 12)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 14).toFloat()
                setColor(COLOR_WHITE)
                setStroke(dp(ctx, 1), COLOR_DIVIDER)
            }
        }
    }

    fun makeActionButton(
        ctx: Context,
        label: String,
        amiri: Typeface?,
        primary: Boolean,
        onClick: () -> Unit
    ): Button {
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(if (primary) COLOR_WHITE else COLOR_DARK)
            minWidth = dp(ctx, 48)
            minHeight = dp(ctx, 48)
            setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
            stateListAnimator = null
            elevation = 0f
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 10).toFloat()
                if (primary) {
                    setColor(COLOR_PRIMARY)
                    setStroke(dp(ctx, 1), COLOR_PRIMARY)
                } else {
                    setColor(COLOR_CHIP)
                    setStroke(dp(ctx, 1), COLOR_BORDER)
                }
            }
            setOnClickListener { onClick() }
        }
    }

    fun makeBadge(ctx: Context, textVal: String, textColor: Int, bgColor: Int): TextView {
        return TextView(ctx).apply {
            text = textVal
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(textColor)
            setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3))
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 8).toFloat()
                setColor(bgColor)
            }
        }
    }

    fun makeMetricRow(ctx: Context, label: String, value: String, amiri: Typeface?, valColor: Int = COLOR_DARK): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ctx, 4), 0, dp(ctx, 4))
        }
        row.addView(
            TextView(ctx).apply {
                text = label
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(COLOR_MUTED)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            TextView(ctx).apply {
                text = value
                typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(valColor)
                gravity = Gravity.END
            }
        )
        return row
    }

    fun makeProportionalBar(ctx: Context, fraction: Float, fillColor: Int, bgColor: Int = COLOR_CHIP): View {
        val clamped = fraction.coerceIn(0f, 1f)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 4).toFloat()
                setColor(bgColor)
            }
        }
        val fillView = View(ctx).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 4).toFloat()
                setColor(fillColor)
            }
        }
        container.addView(fillView, LinearLayout.LayoutParams(0, dp(ctx, 8), clamped.coerceAtLeast(0.01f)))
        if (clamped < 1f) {
            container.addView(View(ctx), LinearLayout.LayoutParams(0, dp(ctx, 8), (1f - clamped).coerceAtLeast(0.0f)))
        }
        return container
    }

    fun makeBannerStateCard(
        ctx: Context,
        amiri: Typeface?,
        title: String,
        message: String,
        isWarning: Boolean,
        onGoToRouterLogin: () -> Unit,
        onRefresh: () -> Unit
    ): LinearLayout {
        val card = makeCard(ctx).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 14).toFloat()
                setColor(if (isWarning) COLOR_WARN_SOFT else COLOR_PRIMARY_SOFT)
                setStroke(dp(ctx, 1), COLOR_DIVIDER)
            }
        }
        card.addView(TextView(ctx).apply {
            text = title
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(if (isWarning) COLOR_WARN else COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(ctx, 4))
        })
        card.addView(TextView(ctx).apply {
            text = message
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(COLOR_DARK)
            setLineSpacing(dp(ctx, 3).toFloat(), 1.15f)
            setPadding(0, 0, 0, dp(ctx, 12))
        })

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
        }
        btnRow.addView(
            makeActionButton(ctx, "فتح لوحة الراوتر", amiri, primary = true, onClick = onGoToRouterLogin),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)).apply {
                marginEnd = dp(ctx, 8)
            }
        )
        btnRow.addView(
            makeActionButton(ctx, "تحديث البيانات", amiri, primary = false, onClick = onRefresh),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48))
        )
        card.addView(btnRow)
        return card
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "—"
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))
    }
}
