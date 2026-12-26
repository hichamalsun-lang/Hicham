package com.hicham.screenassistant

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.UUID

class MainActivity : Activity() {
    companion object { private const val SCREEN_CAPTURE_REQUEST = 7301; private const val PHOTO_PICK_REQUEST = 7302 }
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
    private lateinit var candleCountView: TextView
    private lateinit var sectionHost: LinearLayout
    private lateinit var screenCaptureStatusView: TextView
    private lateinit var photoAnalysisStatusView: TextView
    private lateinit var chartPreview: ImageView
    private lateinit var aiReportHost: LinearLayout
    private var selectedChartBitmap: Bitmap? = null
    private var ocrReceiverRegistered = false
    private var singleScanRequested = false
    private val ocrReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val text = intent?.getStringExtra(ScreenCaptureService.EXTRA_OCR_TEXT).orEmpty()
            if (singleScanRequested) {
                latestBrainResult = null
                val decision = if (text.isBlank() || text.startsWith("تعذر")) {
                    "WAIT — لا تدخل\\nلم أتمكن من قراءة الشاشة. أعد الاسكان وتأكد أن Pocket Option ظاهر."
                } else {
                    "WAIT — لا دخول حالياً\\nتم التقاط الشاشة وقراءة النص، لكن OCR لا يحلل أجسام الشموع والظلال أو اتجاهها. لن أخمّن CALL أو PUT من النص وحده."
                }
                resultView.text = decision
                screenCaptureStatusView.text = decision + if (text.isNotBlank()) "\\n\\nالنص المقروء:\\n" + text.take(1200) else ""
            } else {
                screenCaptureStatusView.text = if (text.isBlank()) "لم يظهر نص مقروء في اللقطة." else "النص المقروء من الشاشة:\\n" + text.take(1800)
            }
            singleScanRequested = false
        }
    }

    private val sections = linkedMapOf<String, LinearLayout>()
    private val demoGate = PocketOptionDemoGate(
        PocketOptionGateConfig(maxAmount = 1.0, maxTradesPerUtcDay = 10, maxDailyLoss = 3.0, maxConsecutiveLosses = 2)
    )
    private lateinit var paperEngine: PaperTradingEngine
    private var latestBrainResult: BrainResult? = null
    private var latestCandles: List<OhlcCandle> = emptyList()
    private val paperRobot = PaperRobotManager()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        paperEngine = PaperTradingEngine(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 18, 16, 12)
        }
        root.addView(TextView(this).apply {
            text = "Hicham AI Scanner"
            textSize = 25f
            setPadding(2, 4, 2, 2)
        })
        root.addView(TextView(this).apply {
            text = "ماسح الإشارات • تحليل متعدد المصادر • محاكاة فقط"
            textSize = 13f
            setPadding(2, 0, 2, 12)
        })

        val navScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        navScroll.addView(nav)
        root.addView(navScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val contentScroll = ScrollView(this)
        sectionHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        contentScroll.addView(sectionHost)
        root.addView(contentScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 1. Main analysis dashboard
        val dashboard = makeSection("النتيجة النهائية", "القرار الموحد بعد تحليل الشموع والتوصيات والاستراتيجيات.")
        resultView = TextView(this).apply {
            text = "WAIT\nلم يبدأ التحليل بعد. أدخل البيانات ثم اضغط تحليل كل المصادر."
            textSize = 18f
            setPadding(14, 18, 14, 18)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        dashboard.addView(resultView, matchWidth())
        chartPreview = ImageView(this).apply {
            visibility = View.GONE
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF151922.toInt())
            setPadding(4, 4, 4, 4)
        }
        dashboard.addView(chartPreview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 520).apply { bottomMargin = 8 })
        photoAnalysisStatusView = TextView(this).apply {
            text = "اختر صورة الشارت لتظهر هنا، ثم اضغط Analyze with AI."
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFF252B36.toInt())
        }
        dashboard.addView(photoAnalysisStatusView, matchWidth())
        dashboard.addView(primaryButton("اختيار صورة الشارت") { chooseChartPhoto() }, matchWidth())
        dashboard.addView(primaryButton("Analyze with AI") { analyzeSelectedPhoto() }, matchWidth())
        aiReportHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dashboard.addView(aiReportHost, matchWidth())
        dashboard.addView(primaryButton("اسكان الشاشة الحالية") { showSection("Demo"); startSingleScreenScan() }, matchWidth())
        dashboard.addView(primaryButton("تحليل كل المصادر") { analyze() }, matchWidth())
        dashboard.addView(TextView(this).apply {
            text = "تنبيه: درجة توافق الأدلة مقياس داخلي وليست احتمال ربح مثبتاً. WAIT يعني لا دخول."
            textSize = 12f
            setPadding(4, 12, 4, 8)
        })
        dashboard.addView(primaryButton("إدخال بيانات الشموع") { showSection("الشموع") }, matchWidth())
        dashboard.addView(primaryButton("إدخال توصية Telegram") { showSection("Telegram") }, matchWidth())

        // 2. Market data
        val market = makeSection("بيانات السوق والشموع", "كل سطر: Open,High,Low,Close — من الأقدم إلى الأحدث. كل سطر شمعة M1.")
        market.addView(label("الأصل / الزوج"))
        assetInput = textField("مثال: EUR/USD OTC", "EUR/USD OTC", singleLine = true)
        market.addView(assetInput, matchWidth())
        market.addView(label("بيانات OHLC — 60 شمعة صحيحة على الأقل"))
        candlesInput = textField("O,H,L,C لكل شمعة، سطر لكل دقيقة", "", singleLine = false)
        candlesInput.minLines = 9
        candlesInput.gravity = Gravity.TOP
        market.addView(candlesInput, matchWidth())
        candleCountView = TextView(this).apply {
            text = "عدد الشموع المقبولة: لم يتم الفحص بعد"
            textSize = 13f
            setPadding(4, 8, 4, 8)
        }
        market.addView(candleCountView)
        market.addView(primaryButton("فحص بيانات الشموع") { inspectCandles() }, matchWidth())
        market.addView(primaryButton("حفظ البيانات والعودة للتحليل") { showSection("التحليل") }, matchWidth())

        // 3. Telegram recommendations
        val telegram = makeSection("توصيات Telegram", "الصق نص التوصية كما وصلك. هذا الحقل اختياري.")
        telegramInput = textField("مثال: EURUSD OTC CALL M1", "", singleLine = false)
        telegramInput.minLines = 4
        telegram.addView(telegramInput, matchWidth())
        telegram.addView(primaryButton("تحليل التوصية مع السوق") { analyze(); showSection("التحليل") }, matchWidth())
        telegram.addView(TextView(this).apply {
            text = "سيتم فحص الزوج والاتجاه والمدة، واستبعاد الرسائل المنتهية أو المتعارضة."
            textSize = 12f
            setPadding(4, 10, 4, 8)
        })

        // 4. Demo order preparation
        val demo = makeSection("Scan شاشة Pocket Option", "اسكان لقطة واحدة هو الوضع الأساسي. المراقبة المستمرة اختيارية. يلزم إذن Android عند بدء الالتقاط.")
        demoAmountInput = numericField("مبلغ الصفقة بالدولار (الحد الأقصى 1)", "1.0")
        demo.addView(demoAmountInput, matchWidth())
        screenCaptureStatusView = TextView(this).apply {
            text = "جاهز للاسكان. اضغط اسكان الآن ثم وافق على إذن Android."
            textSize = 14f
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        demo.addView(label("نتيجة الاسكان وقراءة الشاشة"))
        demo.addView(screenCaptureStatusView, matchWidth())
        demo.addView(primaryButton("اسكان الآن — لقطة واحدة") { startSingleScreenScan() }, matchWidth())
        demo.addView(primaryButton("تشغيل المراقبة المستمرة (اختياري)") { startScreenMonitoring() }, matchWidth())
        demo.addView(primaryButton("إيقاف المراقبة") { stopScreenMonitoring() }, matchWidth())
        demoConfirmCheck = CheckBox(this).apply {
            text = "تأكدت بنفسي أن الحساب المفتوح QT Demo وليس Real"
            isChecked = false
        }
        demo.addView(demoConfirmCheck)
        demo.addView(primaryButton("اعتماد الإشارة وتجهيز أمر Demo") { preparePocketOptionDemoOrder() }, matchWidth())
        demoOrderView = TextView(this).apply {
            text = "لم يتم تجهيز الأمر. الإشارة WAIT — لا يوجد دخول."
            textSize = 15f
            setPadding(12, 14, 12, 14)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        demo.addView(demoOrderView, matchWidth())
        demo.addView(primaryButton("نسخ تفاصيل الأمر") { copyDemoOrder() }, matchWidth())
        demo.addView(TextView(this).apply {
            text = "بعد نسخ التفاصيل افتح Pocket Option بنفسك، وتأكد من ظهور حساب Demo قبل إدخال الصفقة."
            textSize = 12f
            setPadding(4, 10, 4, 8)
        })

        // 5. Paper trades and backtest
        val paper = makeSection("الصفقات التجريبية والاختبار الرجعي", "لا يتم إرسال أي صفقة إلى وسيط. يتم حفظ السجل محلياً على الهاتف.")
        paper.addView(primaryButton("حفظ الإشارة كصفقة تجريبية") { openPaperTrade() }, matchWidth())
        exitPriceInput = numericField("سعر الإغلاق بعد انتهاء المدة", "")
        paper.addView(exitPriceInput, matchWidth())
        paper.addView(primaryButton("تسجيل سعر الإغلاق وحساب النتيجة") { settlePaperTrade() }, matchWidth())
        paperLedgerView = TextView(this).apply {
            text = paperEngine.summary() + "\n" + pendingText()
            textSize = 14f
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        paper.addView(paperLedgerView, matchWidth())
        paper.addView(primaryButton("نتيجة الاختبار الرجعي على البيانات المدخلة") { runBacktest() }, matchWidth())

        // 6. Robot manager
        val robot = makeSection("Robot Manager — محاكاة فقط", "لا يوجد اتصال بالوسيط ولا تنفيذ صفقات حقيقية. لا مارتينجال.")
        strategySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Brain Core Multi Strategy", "RSI + EMA", "Triple Confirm", "Alpha One Safe", "Band Rider", "Alligator", "MACD Sniper")
            )
        }
        robot.addView(label("اختيار ملف الاستراتيجية"))
        robot.addView(strategySpinner, matchWidth())
        stakeInput = numericField("قيمة الصفقة التجريبية", "1.0")
        dailyLossInput = numericField("حد الخسارة اليومي", "3.0")
        profitTargetInput = numericField("هدف الربح", "3.0")
        maxLossStreakInput = numericField("أقصى خسائر متتالية", "2")
        robot.addView(stakeInput, matchWidth())
        robot.addView(dailyLossInput, matchWidth())
        robot.addView(profitTargetInput, matchWidth())
        robot.addView(maxLossStreakInput, matchWidth())
        trailingCheck = CheckBox(this).apply {
            text = "تفعيل حد التراجع المتحرك الافتراضي"
            isChecked = false
        }
        robot.addView(trailingCheck)
        robot.addView(primaryButton("إنشاء وتشغيل الروبوت التجريبي") { startPaperRobot() }, matchWidth())
        robot.addView(primaryButton("إيقاف الروبوت") { robotStatusView.text = paperRobot.stop().display() }, matchWidth())
        robot.addView(primaryButton("تسجيل نتيجة ربح تجريبية") { recordPaperResult(true) }, matchWidth())
        robot.addView(primaryButton("تسجيل نتيجة خسارة تجريبية") { recordPaperResult(false) }, matchWidth())
        robotStatusView = TextView(this).apply {
            text = paperRobot.snapshot().display()
            textSize = 14f
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }
        robot.addView(robotStatusView, matchWidth())

        // Add navigation after sections are created
        listOf(
            "التحليل" to dashboard,
            "الشموع" to market,
            "Telegram" to telegram,
            "Demo" to demo,
            "الصفقات" to paper,
            "الروبوت" to robot
        ).forEach { (name, panel) ->
            sections[name] = panel
            sectionHost.addView(panel, matchWidth())
            nav.addView(Button(this).apply {
                text = name
                textSize = 12f
                setOnClickListener { showSection(name) }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(3, 2, 3, 8) })
        }

        setContentView(root)
        registerOcrReceiver()
        showSection("التحليل")
    }


    private val reportColors = intArrayOf(0xFF35B6FF.toInt(), 0xFFFFB547.toInt(), 0xFFB18CFF.toInt(), 0xFF27C7A5.toInt(), 0xFFFF6F91.toInt())

    private fun addReportHeader(pair: String, trend: String, sentiment: Int, trendColor: Int) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)
            setBackgroundColor(0xFF171D27.toInt())
        }
        header.addView(TextView(this).apply {
            text = "PAIR: $pair"
            textSize = 19f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 0, 0, 8)
        })
        header.addView(TextView(this).apply {
            text = "$trend  •  SENTIMENT $sentiment%"
            textSize = 21f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(trendColor)
        })
        aiReportHost.addView(header, matchWidth())
    }

    private fun addReportCard(title: String, body: String, titleColor: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 14)
            setBackgroundColor(0xFF202733.toInt())
        }
        card.addView(TextView(this).apply {
            text = title.uppercase()
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(titleColor)
            setPadding(0, 0, 0, 8)
        })
        card.addView(TextView(this).apply {
            text = body
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
        })
        aiReportHost.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 9 })
    }

    private fun chooseChartPhoto() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            startActivityForResult(intent, PHOTO_PICK_REQUEST)
        } catch (e: Exception) {
            photoAnalysisStatusView.text = "تعذر فتح معرض الصور: ${e.message}"
        }
    }

    private fun analyzeSelectedPhoto() {
        val bitmap = selectedChartBitmap
        if (bitmap == null) {
            photoAnalysisStatusView.text = "اختر صورة الشارت أولاً من زر اختيار صورة من الهاتف."
            resultView.text = "WAIT — لم يتم اختيار صورة."
            return
        }
        photoAnalysisStatusView.text = "جارٍ تحليل الشموع واستخراج أرقام محور السعر..."
        try {
            val candleAnalysis = CandleImageAnalyzer.analyze(bitmap)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { text ->
                    val levels = SupportResistanceAnalyzer.analyze(bitmap, text)
                    val decision = when (candleAnalysis.direction) {
                        "UP" -> "ميل صاعد بصرياً"
                        "DOWN" -> "ميل هابط بصرياً"
                        else -> "غير واضح"
                    }
                    val bullish = candleAnalysis.candles.count { it.bullish }
                    val bearish = candleAnalysis.candles.size - bullish
                    val sentiment = if (candleAnalysis.candles.isEmpty()) 50 else
                        ((maxOf(bullish, bearish) * 100.0 / candleAnalysis.candles.size).toInt()).coerceIn(50, 95)
                    val isBull = candleAnalysis.direction == "UP"
                    val isBear = candleAnalysis.direction == "DOWN"
                    val pair = Regex("""[A-Z]{3,6}\s*/?\s*[A-Z]{3,6}(?:\s+OTC)?""")
                        .find(text.text.uppercase())?.value ?: "لم يُقرأ اسم الزوج"
                    val trend = when { isBull -> "BULLISH"; isBear -> "BEARISH"; else -> "NEUTRAL / WAIT" }
                    val color = when { isBull -> 0xFF24C879.toInt(); isBear -> 0xFFFF4B55.toInt(); else -> 0xFFFFC857.toInt() }
                    val candleSummary = "شموع مرصودة: ${candleAnalysis.candles.size} | صاعدة: $bullish | هابطة: $bearish"
                    val levelSummary = if (levels.isEmpty()) "لم تُحدد مستويات موثوقة من الصورة." else levels.joinToString("\n") {
                        "${if (it.kind == "RESISTANCE") "مقاومة" else "دعم"}: ${it.priceText ?: "السعر غير مقروء"} — ${it.touches} لمسات تقريبية"
                    }
                    val pattern = when {
                        candleAnalysis.candles.size < 5 -> "بيانات الشموع غير كافية لتحديد نموذج."
                        isBull -> "ميل صاعد مبدئي؛ لا يوجد تأكيد كافٍ لنموذج انعكاسي."
                        isBear -> "ميل هابط مبدئي؛ لا يوجد تأكيد كافٍ لنموذج انعكاسي."
                        else -> "نموذج غير واضح أو حركة عرضية."
                    }
                    val cards = listOf(
                        "Trading Strategy" to (if (isBull) "مراقبة استمرار الصعود بعد إعادة اختبار الدعم؛ لا دخول قبل تأكيد." else if (isBear) "مراقبة استمرار الهبوط بعد إعادة اختبار المقاومة؛ لا دخول قبل تأكيد." else "WAIT — انتظر وضوح الاتجاه."),
                        "In Depth Market Breakdown" to "$candleSummary\n$levelSummary",
                        "Volume and Price Fluctuations" to "حجم التداول الحقيقي غير متاح من لقطة الشاشة ما لم يظهر مؤشر Volume. تذبذب السعر المرئي تقديري من مدى الشموع فقط.",
                        "Current Market Stage" to (if (isBull || isBear) "اتجاه ${if (isBull) "صاعد" else "هابط"} مبدئي." else "مرحلة غير محسومة / تذبذب."),
                        "Key Price Thresholds" to levelSummary,
                        "Price Action and Market Mood" to "الميل: $trend. قراءة الفتائل والأجسام تجريبية وقد تتأثر بألوان المؤشرات.",
                        "Signal Analysis" to "النتيجة الحالية: WAIT. لا توجد إشارة تداول مؤكدة من تحليل الصورة وحده.",
                        "Chart Pattern Recognition" to pattern,
                        "Trend Strength Assessment" to "Sentiment: $sentiment% ${if (isBull) "BULLISH" else if (isBear) "BEARISH" else "غير محسوم"}. هذه نسبة ترجيح بصرية داخلية وليست احتمال نجاح الصفقة.",
                        "Risk Management" to "لا تستخدم مارتينجال. اختبر على Demo فقط، ولا تخاطر بأموال حقيقية اعتماداً على هذا التقرير."
                    )
                    aiReportHost.removeAllViews()
                    addReportHeader(pair, trend, sentiment, color)
                    cards.forEachIndexed { index, item -> addReportCard(item.first, item.second, reportColors[index % reportColors.size]) }
                    resultView.text = "WAIT — $trend | Sentiment $sentiment%\nالتحليل البصري تجريبي وليس توصية مضمونة."
                    photoAnalysisStatusView.text = "اكتمل التحليل البصري: ${candleAnalysis.candles.size} شمعة مرصودة و${levels.size} مستوى محتمل."
                    recognizer.close()
                }
                .addOnFailureListener { error ->
                    recognizer.close()
                    photoAnalysisStatusView.text = "تعذرت قراءة أرقام محور السعر: " + error.message
                    resultView.text = "WAIT — تعذرت قراءة الصورة. أعد المحاولة بصورة أوضح."
                }
            showSection("التحليل")
        } catch (e: Exception) {
            photoAnalysisStatusView.text = "تعذر تحليل الشموع: " + e.message
            resultView.text = "WAIT — تعذر تحليل الصورة. لا تدخل."
        }
    }

        private fun registerOcrReceiver() {
        if (!ocrReceiverRegistered) {
            val filter = IntentFilter(ScreenCaptureService.ACTION_OCR_RESULT)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(ocrReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(ocrReceiver, filter)
            }
            ocrReceiverRegistered = true
        }
    }

    override fun onDestroy() {
        if (ocrReceiverRegistered) {
            unregisterReceiver(ocrReceiver)
            ocrReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun startSingleScreenScan() {
        singleScanRequested = true
        screenCaptureStatusView.text = "بانتظار إذن Android لالتقاط لقطة واحدة..."
        requestScreenCapture()
    }

    private fun startScreenMonitoring() {
        singleScanRequested = false
        screenCaptureStatusView.text = "بانتظار إذن Android لبدء المراقبة المستمرة..."
        requestScreenCapture()
    }

    private fun requestScreenCapture() {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), SCREEN_CAPTURE_REQUEST)
        } catch (e: Exception) {
            screenCaptureStatusView.text = "تعذر طلب إذن التقاط الشاشة: ${e.message}"
        }
    }

    private fun stopScreenMonitoring() {
        stopService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
        screenCaptureStatusView.text = "تم طلب إيقاف مراقبة الشاشة."
    }

    @Deprecated("Deprecated in Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PHOTO_PICK_REQUEST) {
            if (resultCode == RESULT_OK && data?.data != null) {
                try {
                    val uri: Uri = data.data!!
                    @Suppress("DEPRECATION")
                    val bitmap = MediaStore.Images.Media.getBitmap(contentResolver, uri)
                    selectedChartBitmap = bitmap
                    chartPreview.setImageBitmap(bitmap)
                    chartPreview.visibility = View.VISIBLE
                    aiReportHost.removeAllViews()
                    photoAnalysisStatusView.text = "تم اختيار الصورة (${bitmap.width}×${bitmap.height}). راجعها أمامك ثم اضغط Analyze with AI."
                    latestBrainResult = null
                } catch (e: Exception) {
                    selectedChartBitmap = null
                    photoAnalysisStatusView.text = "تعذر فتح الصورة: ${e.message}"
                }
            } else {
                photoAnalysisStatusView.text = "لم يتم اختيار صورة."
            }
            showSection("التحليل")
            return
        }
        if (requestCode != SCREEN_CAPTURE_REQUEST) return
        if (resultCode != RESULT_OK || data == null) {
            screenCaptureStatusView.text = "لم يتم منح إذن التقاط الشاشة. المراقبة متوقفة."
            return
        }
        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            putExtra(ScreenCaptureService.EXTRA_SINGLE_SCAN, singleScanRequested)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
        screenCaptureStatusView.text = "تم منح الإذن وبدء جلسة التقاط الشاشة. افتح Pocket Option؛ الالتقاط لا ينفذ صفقات."
    }

    private fun makeSection(title: String, subtitle: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 14, 4, 24)
            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 20f
                setPadding(2, 4, 2, 6)
            })
            addView(TextView(this@MainActivity).apply {
                text = subtitle
                textSize = 12f
                setPadding(2, 0, 2, 12)
            })
        }
    }

    private fun showSection(name: String) {
        sections.forEach { (key, view) -> view.visibility = if (key == name) View.VISIBLE else View.GONE }
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 15f
        setPadding(2, 16, 2, 6)
    }

    private fun textField(hintText: String, value: String, singleLine: Boolean): EditText =
        EditText(this).apply {
            hint = hintText
            setSingleLine(singleLine)
            if (value.isNotBlank()) setText(value)
            inputType = if (singleLine) InputType.TYPE_CLASS_TEXT else
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }

    private fun numericField(title: String, value: String) = EditText(this).apply {
        hint = title
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        if (value.isNotBlank()) setText(value)
    }

    private fun primaryButton(title: String, action: () -> Unit) = Button(this).apply {
        text = title
        setOnClickListener { action() }
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 8 }

    private fun inspectCandles() {
        latestCandles = BrainCore.parseCandles(candlesInput.text.toString())
        candleCountView.text = "عدد الشموع المقبولة: ${latestCandles.size} من أصل ${candlesInput.text.lines().count { it.isNotBlank() }} سطر. " +
            if (latestCandles.size >= 60) "البيانات كافية للتحليل." else "يلزم 60 شمعة صحيحة على الأقل."
        if (latestCandles.size >= 60) Toast.makeText(this, "بيانات الشموع جاهزة للتحليل.", Toast.LENGTH_SHORT).show()
    }

    private fun analyze() {
        try {
            latestCandles = BrainCore.parseCandles(candlesInput.text.toString())
            inspectCandles()
            val result = BrainCore.analyze(latestCandles, assetInput.text.toString(), telegramInput.text.toString())
            latestBrainResult = result
            resultView.text = result.display()
            showSection("التحليل")
        } catch (e: Exception) {
            latestBrainResult = null
            resultView.text = "تعذر التحليل: ${e.message ?: "راجع بيانات الشموع."}"
            showSection("التحليل")
        }
    }

    private fun preparePocketOptionDemoOrder() {
        try {
            if (!demoConfirmCheck.isChecked) error("أكد أولاً أن الحساب المفتوح QT Demo وليس Real.")
            val result = latestBrainResult ?: error("حلّل البيانات أولاً.")
            if (result.signal == TradeSignal.WAIT) error("الإشارة WAIT؛ لا يوجد دخول.")
            val amount = demoAmountInput.text.toString().toDoubleOrNull() ?: error("أدخل مبلغاً صحيحاً.")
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
            demoOrderView.text = buildString {
                append("تم تجهيز تفاصيل الأمر — QT DEMO فقط\n")
                append("الأصل: ").append(intent.asset).append('\n')
                append("الاتجاه: ").append(intent.direction.name).append('\n')
                append("المبلغ: $").append("%.2f".format(intent.amount)).append('\n')
                append("المدة: ").append(intent.expiryMinutes).append(" دقيقة\n")
                append("درجة توافق الأدلة: ").append(result.score).append("/100\n")
                append("لم يتم إرسال أي أمر إلى المنصة. التنفيذ يدوي فقط.")
            }
        } catch (e: Exception) {
            demoOrderView.text = "لم يتم تجهيز الأمر: ${e.message ?: "تحقق من الإعدادات."}"
        }
        showSection("Demo")
    }

    private fun copyDemoOrder() {
        val order = demoOrderView.text.toString()
        if (!order.startsWith("تم تجهيز تفاصيل الأمر")) {
            Toast.makeText(this, "لا يوجد أمر جاهز للنسخ.", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Pocket Option Demo order", order))
        Toast.makeText(this, "تم نسخ التفاصيل فقط؛ لم يتم إرسال صفقة.", Toast.LENGTH_LONG).show()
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
        showSection("الصفقات")
    }

    private fun settlePaperTrade() {
        try {
            val exit = exitPriceInput.text.toString().toDoubleOrNull() ?: error("أدخل سعر إغلاق صحيحاً.")
            val closed = paperEngine.settle(exit)
            paperLedgerView.text = "أغلقت الصفقة: ${closed.direction} | الدخول ${closed.entryPrice} | الخروج $exit | صافي ${"%.2f".format(closed.pnl)}\n" +
                paperEngine.summary() + "\n" + pendingText()
        } catch (e: Exception) {
            paperLedgerView.text = "تعذر التسوية: ${e.message}"
        }
        showSection("الصفقات")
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
        showSection("الصفقات")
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
        showSection("الروبوت")
    }

    private fun recordPaperResult(isWin: Boolean) {
        val stake = stakeInput.text.toString().toDoubleOrNull()
        if (stake == null || stake <= 0.0) {
            robotStatusView.text = "أدخل قيمة صفقة صحيحة أولاً."
            showSection("الروبوت")
            return
        }
        val paperPnl = if (isWin) stake * 0.8 else -stake
        try {
            robotStatusView.text = paperRobot.recordPaperOutcome(paperPnl).display()
        } catch (e: Exception) {
            robotStatusView.text = e.message ?: "ابدأ الروبوت التجريبي أولاً."
        }
        showSection("الروبوت")
    }
}
