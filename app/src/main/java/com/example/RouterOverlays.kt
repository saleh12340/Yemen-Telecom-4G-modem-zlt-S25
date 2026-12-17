package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.example.RouterTabUiHelpers.COLOR_DARK
import com.example.RouterTabUiHelpers.COLOR_DIVIDER
import com.example.RouterTabUiHelpers.COLOR_MUTED
import com.example.RouterTabUiHelpers.COLOR_PRIMARY
import com.example.RouterTabUiHelpers.COLOR_WHITE
import com.example.RouterTabUiHelpers.dp
import com.example.RouterTabUiHelpers.makeActionButton

internal object RouterOverlays {

    data class LoadingOverlayRefs(
        val root: LinearLayout,
        val urlView: TextView
    )

    data class ErrorOverlayRefs(
        val root: ScrollView,
        val messageView: TextView
    )

    fun createLoadingOverlay(ctx: Context, amiri: Typeface?, initialUrl: String): LoadingOverlayRefs {
        lateinit var urlView: TextView
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(COLOR_WHITE)
            setPadding(dp(ctx, 24), dp(ctx, 24), dp(ctx, 24), dp(ctx, 24))
            visibility = View.VISIBLE

            val logoView = ImageView(ctx).apply {
                setImageResource(R.drawable.zlt_router_icon)
                contentDescription = ctx.getString(R.string.app_name)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val titleView = TextView(ctx).apply {
                text = ctx.getString(R.string.loading_title)
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                setTextColor(COLOR_DARK)
                gravity = Gravity.CENTER
            }
            urlView = TextView(ctx).apply {
                text = "الاتصال المباشر عبر Wi-Fi • $initialUrl"
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(COLOR_MUTED)
                gravity = Gravity.CENTER
            }
            val spinner = ProgressBar(ctx).apply {
                indeterminateTintList = android.content.res.ColorStateList.valueOf(COLOR_PRIMARY)
            }

            addView(logoView, LinearLayout.LayoutParams(dp(ctx, 72), dp(ctx, 72)).apply { bottomMargin = dp(ctx, 14) })
            addView(titleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 6)
            })
            addView(urlView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 18)
            })
            addView(spinner, LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 36)))
        }
        return LoadingOverlayRefs(root, urlView)
    }

    fun createErrorOverlay(
        ctx: Context,
        amiri: Typeface?,
        onRetry: () -> Unit,
        onSwitchScheme: () -> Unit,
        onOpenDiagnostics: () -> Unit,
        onOpenBrowser: () -> Unit
    ): ErrorOverlayRefs {
        lateinit var msgView: TextView
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(COLOR_WHITE)
            setPadding(dp(ctx, 24), dp(ctx, 28), dp(ctx, 24), dp(ctx, 28))

            val iconView = ImageView(ctx).apply {
                setImageResource(R.drawable.zlt_router_icon)
                contentDescription = ctx.getString(R.string.app_name)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val titleView = TextView(ctx).apply {
                text = ctx.getString(R.string.error_title)
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(COLOR_DARK)
                gravity = Gravity.CENTER
            }
            msgView = TextView(ctx).apply {
                text = "تعذر الوصول إلى صفحة الراوتر (${RouterNetworkHelper.DEFAULT_GATEWAY_IP})."
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(COLOR_MUTED)
                gravity = Gravity.CENTER
                setLineSpacing(dp(ctx, 4).toFloat(), 1.18f)
            }
            val tipsCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(ctx, 12).toFloat()
                    setColor(Color.parseColor("#F8FAFC"))
                    setStroke(dp(ctx, 1), COLOR_DIVIDER)
                }
                addView(TextView(ctx).apply {
                    text = "• تأكد من اتصال الهاتف بشبكة Wi-Fi الخاصة براوتر ZLT S25.\n" +
                        "• يمكنك إبقاء بيانات الهاتف مفعّلة، والتطبيق يوجّه حركة الراوتر عبر Wi-Fi.\n" +
                        "• إذا تغيّر عنوان الراوتر لديك، اضغط على زر «الشبكة» لتعديله أو فحصه."
                    typeface = amiri ?: Typeface.DEFAULT
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(COLOR_MUTED)
                    setLineSpacing(dp(ctx, 4).toFloat(), 1.15f)
                })
            }

            val primaryRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val retryBtn: Button = makeActionButton(ctx, ctx.getString(R.string.btn_retry), amiri, primary = true, onClick = onRetry)
            val switchBtn: Button = makeActionButton(ctx, ctx.getString(R.string.btn_switch_scheme), amiri, primary = false, onClick = onSwitchScheme)
            primaryRow.addView(retryBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)).apply {
                marginEnd = dp(ctx, 8)
            })
            primaryRow.addView(switchBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)))

            val secondaryRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val diagBtn = makeActionButton(ctx, "فحص الشبكة والعنوان", amiri, primary = false, onClick = onOpenDiagnostics)
            val extBtn = makeActionButton(ctx, "فتح في المتصفح", amiri, primary = false, onClick = onOpenBrowser)
            secondaryRow.addView(diagBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)).apply {
                marginEnd = dp(ctx, 8)
            })
            secondaryRow.addView(extBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)))

            addView(iconView, LinearLayout.LayoutParams(dp(ctx, 64), dp(ctx, 64)).apply { bottomMargin = dp(ctx, 12) })
            addView(titleView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 8)
            })
            addView(msgView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 14)
            })
            addView(tipsCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 18)
            })
            addView(primaryRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(ctx, 10)
            })
            addView(secondaryRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            setBackgroundColor(COLOR_WHITE)
            visibility = View.GONE
            addView(inner)
        }
        return ErrorOverlayRefs(scroll, msgView)
    }
}
