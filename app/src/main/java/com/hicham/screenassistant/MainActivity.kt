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
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.CookieManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.initialize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
    private var pocketWebView: WebView? = null
    private lateinit var pocketStatusView: TextView
    private lateinit var screenCaptureStatusView: TextView
    private lateinit var photoAnalysisStatusView: TextView
    private lateinit var chartPreview: ImageView
    private lateinit var aiReportHost: LinearLayout
    private var selectedChartBitmap: Bitmap? = null
    private var firebaseConfigured = false
    private var ocrReceiverRegistered = false
    private var singleScanRequested = false
    private val ocrReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val text = intent?.getStringExtra(ScreenCaptureService.EXTRA_OCR_TEXT).orEmpty()
            if (singleScanRequested) {
                latestBrainResult = null
                val decision = if (text.isBlank() || text.startsWith("تعذر")) {
                    "WAIT — لا تدخل\nلم أتمكن من قراءة الشاشة. أعد الاسكان وتأكد أن Pocket Option ظاهر."
                } else {
                    "WAIT — لا دخول حالياً\nتم التقاط الشاشة وقراءة النص، لكن OCR لا يحلل أجسام الشموع والظلال أو اتجاهها. لن أخمّن CALL أو PUT من النص وحده."
                }
                resultView.text = decision
                screenCaptureStatusView.text = decision + if (text.isNotBlank()) "\n\nالنص المقروء:\n" + text.take(1200) else ""
            } else {
                screenCaptureStatusView.text = if (text.isBlank()) "لم يظهر نص مقروء في اللقطة." else "النص المقروء من الشاشة:\n" + text.take(1800)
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
        val firebaseApp = Firebase.initialize(context = this)
        firebaseConfigured = firebaseApp != null
        if (firebaseConfigured) {
            Firebase.appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        }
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
        val telegram = makeSection("توصيات Telegram", "المصادر المختارة للتوصيات. الاستقبال التلقائي يتطلب ربط Bot API ومنح البوت صلاحية الوصول لكل قناة.")
        telegram.addView(TextView(this).apply {
            text = "المصادر المختارة — بانتظار الربط الفعلي:\n" +
                "1) https://t.me/jamesmartinsignalsfree — قناة عامة\n" +
                "2) https://t.me/pocket_option_live — قناة عامة\n" +
                "3) https://t.me/+i1AoavK4ZvA3Y2Vh — رابط دعوة خاص، يحتاج انضماماً وصلاحية وصول\n\n" +
                "ملاحظة: وجود الرابط وحده لا يتيح قراءة الرسائل. لن تُحسب دقة أي قناة قبل وصول رسائلها ووجود بيانات سعر موثوقة للتحقق."
            textSize = 13f
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFFEFEFEF.toInt())
        }, matchWidth())
        telegramInput = textField("الصق نص التوصية هنا للتحليل اليدوي مؤقتاً", "", singleLine = false)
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

        // 5. Pocket Option mobile web screen
        val pocket = makeSection("Pocket Option", "فتح المنصة داخل التطبيق بوضع الموبايل الطبيعي. تسجيل الدخول والشارت يعتمدان على دعم الموقع لـ WebView.")
        pocket.addView(primaryButton("فتح / تحديث Pocket Option") {
            pocketStatusView.text = "جارٍ فتح الموقع..."
            pocketWebView?.loadUrl("https://pocketoption.com/")
        }, matchWidth())
        pocketStatusView = TextView(this).apply {
            text = "اضغط فتح Pocket Option لبدء التحميل."
            textSize = 13f
            setPadding(10, 10, 10, 10)
        }
        pocket.addView(pocketStatusView, matchWidth())
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    pocketStatusView.text = "جارٍ تحميل Pocket Option..."
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    pocketStatusView.text = "تم تحميل الصفحة. إذا لم يظهر الشارت أو تسجيل الدخول، فقد يكون الموقع لا يدعم هذه الميزة داخل WebView."
                }
                override fun onReceivedError(view: WebView?, request: android.webkit.WebResourceRequest?, error: android.webkit.WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        pocketStatusView.text = "تعذر تحميل الصفحة: ${error?.description ?: "خطأ اتصال"}. تحقق من الإنترنت ثم أعد المحاولة."
                    }
                }
            }
            webChromeClient = WebChromeClient()
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        pocketWebView = web
        pocket.addView(web, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (650 * resources.displayMetrics.density).toInt()
        ).apply { bottomMargin = 12 })

        // 6. Paper trades and backtest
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
            "Pocket Option" to pocket,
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

        if (!firebaseConfigured) {
            photoAnalysisStatusView.text = "اتصال Gemini غير مهيأ بعد. يلزم ملف Firebase الآمن في نسخة البناء."
            resultView.text = "WAIT — إعداد Firebase غير مكتمل؛ لا تدخل."
            return
        }

        photoAnalysisStatusView.text = "جارٍ إرسال صورة الشارت إلى Gemini AI..."
        resultView.text = "WAIT — التحليل جارٍ، لا تدخل أثناء الانتظار."
        aiReportHost.removeAllViews()

        CoroutineScope(Dispatchers.Main).launch {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                    .generativeModel("gemini-4-hydrogen")
                val prompt = content {
                    image(bitmap)
                    text(
                        """
                        You are a careful visual chart-reading assistant for Pocket Option.
                        Analyze ONLY what is clearly visible in this screenshot.
                        Do not invent pair names, prices, timeframes, volume, indicators, candle values,
                        support/resistance prices, or market facts. If a value is unreadable, say "غير مقروء".
                        Distinguish candle bodies from wicks. Mention that screenshot-based conclusions
                        are uncertain and that OTC prices may not represent an exchange market.
                        Never promise profit. Never recommend martingale. This is analysis only;
                        no trade may be executed.
                        
                        Return the report in Arabic, using exactly these headings:
                        PAIR:
                        TREND: BULLISH / BEARISH / NEUTRAL
                        SENTIMENT: number from 0 to 100, or "غير متاح"
                        SIGNAL: CALL / PUT / WAIT
                        TRADING STRATEGY:
                        IN DEPTH MARKET BREAKDOWN:
                        VOLUME AND PRICE FLUCTUATIONS:
                        CURRENT MARKET STAGE:
                        KEY PRICE THRESHOLDS:
                        PRICE ACTION AND MARKET MOOD:
                        SIGNAL ANALYSIS:
                        CHART PATTERN RECOGNITION:
                        TREND STRENGTH ASSESSMENT:
                        RISK MANAGEMENT:
                        
                        Use SIGNAL: WAIT whenever the chart is blurry, cropped, lacks enough candles,
                        or evidence is conflicting. A directional trend alone is NOT enough for CALL or PUT.
                        Explain the visible reasons briefly. For support/resistance, give numeric prices only
                        if readable on the screenshot; otherwise describe the zone without fabricating a number.
                        For volume, say unavailable unless a volume indicator is visibly present.
                        """.trimIndent()
                    )
                }
                val response = model.generateContent(prompt)
                val report = response.text?.trim().orEmpty()
                if (report.isBlank()) error("لم يرجع Gemini تقريراً قابلاً للعرض.")

                val pair = Regex("(?im)^PAIR:\\s*(.+)$").find(report)?.groupValues?.get(1)?.trim()
                    ?: "غير محدد من الصورة"
                val trend = Regex("(?im)^TREND:\\s*(BULLISH|BEARISH|NEUTRAL)")
                    .find(report)?.groupValues?.get(1)?.uppercase() ?: "NEUTRAL"
                val sentiment = Regex("(?im)^SENTIMENT:\\s*(\\d{1,3})")
                    .find(report)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100) ?: 50
                val signal = Regex("(?im)^SIGNAL:\\s*(CALL|PUT|WAIT)")
                    .find(report)?.groupValues?.get(1)?.uppercase() ?: "WAIT"
                val trendColor = when (trend) {
                    "BULLISH" -> 0xFF24C879.toInt()
                    "BEARISH" -> 0xFFFF4B55.toInt()
                    else -> 0xFFFFC857.toInt()
                }

                aiReportHost.removeAllViews()
                addReportHeader(pair, trend, sentiment, trendColor)
                addReportCard("Gemini AI — Full Chart Report", report, reportColors[0])
                resultView.text = "$signal — $trend | Sentiment $sentiment%\nتحليل بصري بالذكاء الاصطناعي؛ راجع الصورة بنفسك ولا تعتبره ضماناً للربح."
                photoAnalysisStatusView.text = "اكتمل تحليل الصورة بواسطة Gemini AI."
            } catch (e: Exception) {
                aiReportHost.removeAllViews()
                resultView.text = "WAIT — تعذر إكمال تحليل Gemini. لا تدخل."
                photoAnalysisStatusView.text =
                    "فشل اتصال Gemini: ${e.message ?: "خطأ غير معروف"}. تأكد لاحقاً من إعداد Firebase وApp Check."
            }
            showSection("التحليل")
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val web = pocketWebView
        if (sections["Pocket Option"]?.visibility == View.VISIBLE && web?.canGoBack() == true) {
            web.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (ocrReceiverRegistered) {
            unregisterReceiver(ocrReceiver)
            ocrReceiverRegistered = false
        }
        pocketWebView?.apply {
            stopLoading()
            loadUrl("about:blank")
            removeAllViews()
            destroy()
        }
        pocketWebView = null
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
