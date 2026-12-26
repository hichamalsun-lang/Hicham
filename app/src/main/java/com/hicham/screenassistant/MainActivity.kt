package com.hicham.screenassistant

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var pricesInput: EditText
    private lateinit var telegramInput: EditText
    private lateinit var resultView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
        }
        val scroll = ScrollView(this)
        scroll.addView(page)
        page.addView(TextView(this).apply { text = "Hicham AI Scanner"; textSize = 26f })
        page.addView(TextView(this).apply {
            text = "محرك التحليل التجريبي • إشارات فقط — لا ينفذ صفقات"
            textSize = 14f
        })
        page.addView(label("1) أسعار الإغلاق — 20 سعراً على الأقل"))
        pricesInput = EditText(this).apply {
            hint = "مثال: 1.0821, 1.0824, 1.0820 ..."
            minLines = 3
            gravity = android.view.Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        page.addView(pricesInput, matchWidth())
        page.addView(label("2) توصية Telegram (اختياري)"))
        telegramInput = EditText(this).apply {
            hint = "الصق نص التوصية هنا"
            minLines = 2
            gravity = android.view.Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        page.addView(telegramInput, matchWidth())
        page.addView(Button(this).apply {
            text = "حلّل وأظهر الإشارة"
            setOnClickListener { analyze() }
        }, matchWidth())
        resultView = TextView(this).apply {
            text = "النتيجة: WAIT\nأدخل أسعار الإغلاق ثم اضغط تحليل."
            textSize = 18f
            setPadding(0, 24, 0, 12)
        }
        page.addView(resultView)
        page.addView(TextView(this).apply {
            text = "تنبيه: المؤشر تجريبي ويحتاج اختباراً تاريخياً وتجريبياً. لا تستخدمه كضمان للربح. لا يوجد تنفيذ آلي أو مارتينجال."
            textSize = 13f
        })
        setContentView(scroll)
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
        setPadding(0, 22, 0, 8)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun analyze() {
        val closes = SignalEngine.parsePrices(pricesInput.text.toString())
        val result = SignalEngine.analyze(closes, telegramInput.text.toString())
        resultView.text = result.toDisplayText()
    }
}
