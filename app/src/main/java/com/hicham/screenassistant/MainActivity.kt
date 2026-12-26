package com.hicham.screenassistant

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var assetInput: EditText
    private lateinit var candlesInput: EditText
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
        page.addView(TextView(this).apply {
            text = "Hicham AI Scanner • Brain v0.6"
            textSize = 25f
        })
        page.addView(TextView(this).apply {
            text = "محرك متعدد الاستراتيجيات • تحليل فقط دون تنفيذ صفقات"
            textSize = 14f
        })
        page.addView(label("1) الأصل / الزوج"))
        assetInput = EditText(this).apply {
            setSingleLine(true)
            setText("EUR/USD OTC")
            hint = "مثال: EUR/USD OTC"
        }
        page.addView(assetInput, matchWidth())
        page.addView(label("2) بيانات الشموع OHLC — 60 شمعة على الأقل"))
        page.addView(TextView(this).apply {
            text = "كل سطر بالترتيب: Open,High,Low,Close\nمن الأقدم إلى الأحدث. مثال: 1.0821,1.0830,1.0818,1.0827"
            textSize = 13f
        })
        candlesInput = EditText(this).apply {
            hint = "1.0821,1.0830,1.0818,1.0827\n..."
            minLines = 8
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        page.addView(candlesInput, matchWidth())
        page.addView(label("3) توصية Telegram (اختياري)"))
        telegramInput = EditText(this).apply {
            hint = "EUR/USD OTC CALL 1M"
            minLines = 2
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        page.addView(telegramInput, matchWidth())
        page.addView(Button(this).apply {
            text = "حلّل كل المصادر"
            setOnClickListener { analyze() }
        }, matchWidth())
        resultView = TextView(this).apply {
            text = "النتيجة: WAIT\nأدخل 60 شمعة OHLC على الأقل."
            textSize = 17f
            setPadding(0, 24, 0, 16)
        }
        page.addView(resultView)
        page.addView(TextView(this).apply {
            text = "النسخة تجريبية. الإحصاءات وصفية والدرجة ليست احتمال ربح. لا يوجد اتصال تلقائي بتيليجرام أو تنفيذ أوامر أو مارتينجال. اختبر على حساب تجريبي فقط."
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
        val candles = BrainCore.parseCandles(candlesInput.text.toString())
        val result = BrainCore.analyze(candles, assetInput.text.toString(), telegramInput.text.toString())
        resultView.text = result.display()
    }
}
