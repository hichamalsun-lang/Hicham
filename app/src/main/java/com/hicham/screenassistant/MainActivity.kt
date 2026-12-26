package com.hicham.screenassistant

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var assetInput: EditText
    private lateinit var candlesInput: EditText
    private lateinit var telegramInput: EditText
    private lateinit var resultView: TextView
    private lateinit var robotStatusView: TextView
    private lateinit var stakeInput: EditText
    private lateinit var dailyLossInput: EditText
    private lateinit var profitTargetInput: EditText
    private lateinit var maxLossStreakInput: EditText
    private lateinit var strategySpinner: Spinner
    private lateinit var trailingCheck: CheckBox
    private lateinit var exitPriceInput: EditText
    private lateinit var paperLedgerView: TextView
    private lateinit var demoAmountInput: EditText
    private lateinit var demoConfirmCheck: CheckBox
    private lateinit var demoOrderView: TextView
    private val demoGate = PocketOptionDemoGate(PocketOptionGateConfig(maxAmount = 1.0, maxTradesPerUtcDay = 10, maxDailyLoss = 3.0, maxConsecutiveLosses = 2))
    private lateinit var paperEngine: PaperTradingEngine
    private var latestBrainResult: BrainResult? = null
    private var latestCandles: List<OhlcCandle> = emptyList()
    private val paperRobot = PaperRobotManager()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        paperEngine = PaperTradingEngine(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
        }
        val scroll = ScrollView(this)
        scroll.addView(page)
        page.addView(TextView(this).apply {
            text = "Hicham AI Scanner • Brain v0.8"
            textSize = 25f
        })
        page.addView(TextView(this).apply {
            text = "تحليل متعدد المصادر + Robot Manager + سجل صفقات واختبار رجعي"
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
            text = "كل سطر بالترتيب: Open,High,Low,Close\nمن الأقدم إلى الأحدث. للاختبار الرجعي اعتبر كل سطر شمعة M1."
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
            setPadding(0, 24, 0, 10)
        }
        page.addView(resultView)

        page.addView(label("4) تجهيز أمر Pocket Option QT Demo — تأكيد يدوي"))
        page.addView(TextView(this).apply {
            text = "هذا القسم لا يتصل بالمنصة ولا يرسل أوامر تلقائياً. يجهّز تفاصيل الصفقة لنسخها، ثم تفتح Pocket Option وتنفذها بنفسك بعد التأكد أن الحساب Demo."
            textSize = 13f
        })
        demoAmountInput = numericField("مبلغ الصفقة بالدولار (الحد الأقصى 1)", "1.0")
        page.addView(demoAmountInput, matchWidth())
        demoConfirmCheck = CheckBox(this).apply {
            text = "تأكدت بنفسي أن الحساب المفتوح هو QT Demo وليس Real"
            isChecked = false
        }
        page.addView(demoConfirmCheck)
        page.addView(Button(this).apply {
            text = "اعتماد الإشارة وتجهيز أمر Demo"
            setOnClickListener { preparePocketOptionDemoOrder() }
        }, matchWidth())
        demoOrderView = TextView(this).apply {
            text = "لا يوجد أمر جاهز. حلّل الشموع أولاً."
            textSize = 15f
            setPadding(0, 12, 0, 16)
        }
        page.addView(demoOrderView)
        page.addView(Button(this).apply {
            text = "نسخ تفاصيل الأمر"
            setOnClickListener {
                val order = demoOrderView.text.toString()
                if (!order.contains("الأمر جاهز")) {
                    Toast.makeText(this@MainActivity, "جهّز الأمر أولاً.", Toast.LENGTH_SHORT).show()
                } else {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Pocket Option Demo order", order))
                    Toast.makeText(this@MainActivity, "تم نسخ تفاصيل الأمر. لم يتم إرسال صفقة.", Toast.LENGTH_LONG).show()
                }
            }
        }, matchWidth())

        page.addView(Button(this).apply {
            text = "حفظ الإشارة كصفقة تجريبية"
            setOnClickListener { openPaperTrade() }
        }, matchWidth())
        page.addView(label("4) تسوية الصفقة التجريبية"))
        exitPriceInput = numericField("أدخل سعر الإغلاق بعد انتهاء المدة", "")
        page.addView(exitPriceInput, matchWidth())
        page.addView(Button(this).apply {
            text = "تسجيل سعر الإغلاق وحساب النتيجة"
            setOnClickListener { settlePaperTrade() }
        }, matchWidth())
        paperLedgerView = TextView(this).apply {
            text = paperEngine.summary() + "\n" + pendingText()
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        page.addView(paperLedgerView)
        page.addView(Button(this).apply {
            text = "اختبار رجعي على الشموع المدخلة"
            setOnClickListener { runBacktest() }
        }, matchWidth())

        page.addView(label("5) Robot Manager — وضع محاكاة فقط"))
        page.addView(TextView(this).apply {
            text = "اختيار ملف الاستراتيجية وإدارة المخاطر. لا يوجد اتصال بالوسيط ولا تنفيذ صفقات حقيقية."
            textSize = 13f
        })
        strategySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("BrainCore Multi-Strategy", "RSI + EMA", "Triple Confirm", "Alpha One Safe", "Band Rider", "Alligator", "MACD Sniper")
            )
        }
        page.addView(strategySpinner, matchWidth())
        stakeInput = numericField("قيمة الصفقة التجريبية", "1.0")
        dailyLossInput = numericField("حد الخسارة اليومي", "3.0")
        profitTargetInput = numericField("هدف الربح", "3.0")
        maxLossStreakInput = numericField("أقصى خسائر متتالية", "2")
        page.addView(stakeInput, matchWidth())
        page.addView(dailyLossInput, matchWidth())
        page.addView(profitTargetInput, matchWidth())
        page.addView(maxLossStreakInput, matchWidth())
        trailingCheck = CheckBox(this).apply {
            text = "تفعيل حد التراجع المتحرك الافتراضي (Trailing)"
            isChecked = false
        }
        page.addView(trailingCheck)
        page.addView(Button(this).apply {
            text = "إنشاء / تشغيل الروبوت التجريبي"
            setOnClickListener { startPaperRobot() }
        }, matchWidth())
        page.addView(Button(this).apply {
            text = "إيقاف الروبوت"
            setOnClickListener { robotStatusView.text = paperRobot.stop().display() }
        }, matchWidth())
        page.addView(Button(this).apply {
            text = "تسجيل نتيجة ربح تجريبية"
            setOnClickListener { recordPaperResult(true) }
        }, matchWidth())
        page.addView(Button(this).apply {
            text = "تسجيل نتيجة خسارة تجريبية"
            setOnClickListener { recordPaperResult(false) }
        }, matchWidth())
        robotStatusView = TextView(this).apply {
            text = paperRobot.snapshot().display()
            textSize = 15f
            setPadding(0, 16, 0, 20)
        }
        page.addView(robotStatusView)
        page.addView(TextView(this).apply {
            text = "مهم: سجل الصفقات محفوظ على الهاتف. نتائج الاختبار الرجعي تعتمد على افتراض شموع M1 وعائد 80% ولا تشمل السبريد أو الانزلاق. لا مارتينجال ولا تنفيذ تداول حقيقي."
            textSize = 13f
            setPadding(0, 18, 0, 12)
        })
        setContentView(scroll)
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
        setPadding(0, 22, 0, 8)
    }

    private fun numericField(title: String, value: String) = EditText(this).apply {
        hint = title
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        if (value.isNotBlank()) setText(value)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun analyze() {
        try {
            latestCandles = BrainCore.parseCandles(candlesInput.text.toString())
            val result = BrainCore.analyze(latestCandles, assetInput.text.toString(), telegramInput.text.toString())
            latestBrainResult = result
            resultView.text = result.display()
        } catch (e: Exception) {
            latestBrainResult = null
            resultView.text = "تعذر التحليل: ${e.message ?: "راجع بيانات الشموع."}"
        }
    }


    private fun preparePocketOptionDemoOrder() {
        try {
            if (!demoConfirmCheck.isChecked) {
                demoOrderView.text = "مرفوض: أكد أولاً أن الحساب المفتوح QT Demo وليس Real."
                return
            }
            val result = latestBrainResult ?: error("حلّل البيانات أولاً.")
            if (result.signal == TradeSignal.WAIT) error("الإشارة WAIT؛ لا يوجد دخول.")
            val amount = demoAmountInput.text.toString().toDoubleOrNull()
                ?: error("أدخل مبلغاً صحيحاً.")
            val minutes = result.minutes ?: error("مدة الإشارة غير محددة.")
            val intent = PocketOptionTradeIntent(
                signalId = UUID.randomUUID().toString(),
                asset = assetInput.text.toString().trim(),
                direction = result.signal,
                expiryMinutes = minutes,
                amount = amount,
                environment = BrokerEnvironment.DEMO
            )
            if (!demoGate.armDemoOnly()) error("بوابة Demo متوقفة بسبب حد المخاطر.")
            val gateResult = demoGate.validate(intent)
            if (!gateResult.approved) error(gateResult.reason)
            val orderText = buildString {
                append("الأمر جاهز — QT DEMO فقط\\n")
                append("الأصل: ").append(intent.asset).append('\\n')
                append("الاتجاه: ").append(intent.direction.name).append('\\n')
                append("المبلغ: $").append("%.2f".format(intent.amount)).append('\\n')
                append("المدة: ").append(intent.expiryMinutes).append(" دقيقة\\n")
                append("درجة الإشارة: ").append(result.score).append("/100\\n")
                append("الحالة: اعتماد محلي فقط؛ لم يُرسل أي أمر إلى Pocket Option.\\n")
                append("افتح المنصة يدوياً، تحقق من Demo، ثم أدخل التفاصيل بنفسك.")
            }
            demoOrderView.text = orderText
        } catch (e: Exception) {
            demoOrderView.text = "لم يتم تجهيز الأمر: ${e.message ?: "تحقق من الإعدادات."}"
        }
    }

    private fun openPaperTrade() {
        try {
            val result = latestBrainResult ?: error("حلّل البيانات أولاً.")
            val stake = stakeInput.text.toString().toDoubleOrNull() ?: 1.0
            val trade = paperEngine.openFromSignal(result, assetInput.text.toString(), latestCandles, stake)
            paperLedgerView.text = if (trade == null) {
                "لم تُفتح صفقة: الإشارة WAIT أو توجد صفقة معلقة بالفعل.\n" + paperEngine.summary() + "\n" + pendingText()
            } else {
                "تم حفظ صفقة ${trade.direction} تجريبية عند ${trade.entryPrice} لمدة ${trade.durationMinutes} دقيقة. أدخل سعر الإغلاق بعد انتهاء المدة.\n" +
                    paperEngine.summary() + "\n" + pendingText()
            }
        } catch (e: Exception) {
            paperLedgerView.text = "تعذر حفظ الصفقة: ${e.message}"
        }
    }

    private fun settlePaperTrade() {
        try {
            val exit = exitPriceInput.text.toString().toDouble()
            val closed = paperEngine.settle(exit)
            paperLedgerView.text = "أغلقت الصفقة: ${closed.direction} | الدخول ${closed.entryPrice} | الخروج $exit | صافي ${"%.2f".format(closed.pnl)}\n" +
                paperEngine.summary() + "\n" + pendingText()
        } catch (e: Exception) {
            paperLedgerView.text = "تعذر التسوية: ${e.message}"
        }
    }

    private fun pendingText(): String {
        val p = paperEngine.pendingTrade() ?: return "لا توجد صفقة معلقة."
        return "صفقة معلقة: ${p.asset} ${p.direction} | دخول ${p.entryPrice} | مدة ${p.durationMinutes} دقيقة."
    }

    private fun runBacktest() {
        try {
            val candles = BrainCore.parseCandles(candlesInput.text.toString())
            val stake = stakeInput.text.toString().toDoubleOrNull() ?: 1.0
            val report = paperEngine.backtest(candles, assetInput.text.toString(), stake)
            paperLedgerView.text = report.display() + "\n\n" + paperEngine.summary() + "\n" + pendingText()
        } catch (e: Exception) {
            paperLedgerView.text = "تعذر الاختبار الرجعي: ${e.message}"
        }
    }

    private fun startPaperRobot() {
        try {
            val stake = stakeInput.text.toString().toDouble()
            val settings = RobotSettings(
                strategyName = strategySpinner.selectedItem.toString(),
                stake = stake,
                dailyLossLimit = dailyLossInput.text.toString().toDouble(),
                profitTarget = profitTargetInput.text.toString().toDouble(),
                maxLossStreak = maxLossStreakInput.text.toString().toInt(),
                trailingEnabled = trailingCheck.isChecked,
                trailingGiveback = stake * 1.5,
                martingaleEnabled = false
            )
            robotStatusView.text = paperRobot.start(settings).display()
        } catch (e: Exception) {
            robotStatusView.text = "تعذر تشغيل الروبوت: ${e.message ?: "تحقق من الإعدادات."}"
        }
    }

    private fun recordPaperResult(isWin: Boolean) {
        val stake = stakeInput.text.toString().toDoubleOrNull()
        if (stake == null || stake <= 0.0) {
            robotStatusView.text = "أدخل قيمة صفقة صحيحة أولاً."
            return
        }
        val paperPnl = if (isWin) stake * 0.8 else -stake
        try {
            robotStatusView.text = paperRobot.recordPaperOutcome(paperPnl).display()
        } catch (e: Exception) {
            robotStatusView.text = e.message ?: "ابدأ الروبوت التجريبي أولاً."
        }
    }
}
