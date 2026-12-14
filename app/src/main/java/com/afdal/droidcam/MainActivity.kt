package com.afdal.droidcam

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val bg = Color.rgb(8, 13, 10)
    private val panel = Color.rgb(19, 27, 22)
    private val green = Color.rgb(57, 245, 107)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 174, 160)

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var addressText: TextView
    private lateinit var streamButton: Button

    private var cameraProvider: ProcessCameraProvider? = null
    private var useFrontCamera = false
    private var streaming = false
    private var server: MjpegServer? = null

    private val cameraExecutor = Executors.newSingleThreadExecutor()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else statusText.text = "Izin kamera diperlukan."
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun makeButton(
        value: String,
        primary: Boolean,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = value
            textSize = 13f
            isAllCaps = false
            setTextColor(if (primary) Color.BLACK else green)
            background = rounded(
                if (primary) green else Color.rgb(29, 43, 33),
                14
            )
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { action() }
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panel, 20)
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }
    }

    private fun addSpace(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun addCard(
        parent: LinearLayout,
        card: LinearLayout,
        bottom: Int = 12
    ) {
        parent.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(bottom)
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            clipToPadding = false
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(26))
        }

        // HEADER
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = TextView(this).apply {
            text = "◉"
            textSize = 29f
            setTextColor(green)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(20, 53, 31), 15)
        }
        header.addView(
            logo,
            LinearLayout.LayoutParams(dp(52), dp(52))
        )

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brand.addView(makeText("AFDAL", 12f, muted, true))
        brand.addView(makeText("DROIDCAM", 22f, white, true))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))

        val pro = TextView(this).apply {
            text = "PRO"
            textSize = 11f
            setTextColor(green)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = rounded(Color.rgb(22, 55, 33), 20)
        }
        header.addView(pro)
        root.addView(header)

        addSpace(root, 22)

        // CONNECTION STATUS
        val connection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.rgb(18, 37, 25), 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        connection.addView(makeText("●", 13f, green, true))
        val connectionLabel = makeText(
            "  LOCAL CAMERA SYSTEM",
            12f,
            white,
            true
        )
        connection.addView(connectionLabel)
        connection.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        connection.addView(makeText("READY", 11f, green, true))
        root.addView(connection)

        addSpace(root, 18)

        // CAMERA PREVIEW CARD
        val previewCard = makeCard()
        val previewHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        previewHeader.addView(
            makeText("LIVE PREVIEW", 13f, white, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        previewHeader.addView(makeText("● CAMERA", 11f, green, true))
        previewCard.addView(previewHeader)
        addSpace(previewCard, 13)

        val previewFrame = FrameLayout(this).apply {
            background = rounded(Color.BLACK, 16)
            clipToOutline = true
        }

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        previewFrame.addView(
            previewView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val previewTag = TextView(this).apply {
            text = "  LIVE  "
            textSize = 10f
            setTextColor(Color.BLACK)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = rounded(green, 20)
        }

        previewFrame.addView(
            previewTag,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(dp(10), dp(10), 0, 0)
            }
        )

        previewCard.addView(
            previewFrame,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(235)
            )
        )

        addSpace(previewCard, 12)
        statusText = makeText("Menyiapkan kamera...", 12f, muted)
        previewCard.addView(statusText)

        addCard(root, previewCard, 14)

        // CAMERA ACTIONS
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val switchButton = makeButton("↻  Ganti Kamera", false) {
            useFrontCamera = !useFrontCamera
            startCamera()
        }

        actionRow.addView(
            switchButton,
            LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                rightMargin = dp(6)
            }
        )

        streamButton = makeButton("▶  MULAI STREAM", true) {
            if (streaming) stopStreaming() else startStreaming()
        }

        actionRow.addView(
            streamButton,
            LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                leftMargin = dp(6)
            }
        )
        root.addView(actionRow)

        addSpace(root, 18)

        // CAMERA INFORMATION
        val infoCard = makeCard()
        infoCard.addView(makeText("CAMERA INFORMATION", 12f, green, true))
        addSpace(infoCard, 13)

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun infoTile(title: String, value: String): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Color.rgb(29, 40, 32), 13)
                setPadding(dp(11), dp(12), dp(8), dp(12))
                addView(makeText(title, 10f, muted, true))
                addView(makeText(value, 15f, white, true))
            }
        }

        listOf(
            "SOURCE" to "CameraX",
            "SERVER" to "MJPEG",
            "PORT" to "8080"
        ).forEach { item ->
            val tile = infoTile(item.first, item.second)
            infoRow.addView(
                tile,
                LinearLayout.LayoutParams(0, dp(65), 1f).apply {
                    marginEnd = dp(7)
                }
            )
        }
        infoCard.addView(infoRow)
        addCard(root, infoCard)

        // CONNECTION ADDRESS
        val networkCard = makeCard()
        networkCard.addView(makeText("LAPTOP CONNECTION", 12f, green, true))
        addSpace(networkCard, 8)
        addressText = makeText(
            "Alamat kamera: belum aktif",
            13f,
            white
        )
        networkCard.addView(addressText)
        addSpace(networkCard, 6)
        networkCard.addView(
            makeText("Pastikan HP dan laptop terhubung ke jaringan Wi-Fi yang sama.", 11f, muted)
        )
        addCard(root, networkCard)

        addSpace(root, 10)
        val footer = makeText(
            "SIMPLE  •  POWERFUL  •  WIRELESS\nDeveloped by Afdal Zikri",
            11f,
            muted
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        root.addView(footer)

        scroll.addView(
            root,
            ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(scroll)

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            cameraProvider = future.get()

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val selector = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(
                    ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                )
                .build()

            analysis.setAnalyzer(cameraExecutor) { image ->
                try {
                    if (streaming) {
                        YuvConverter.toJpeg(image)?.let { jpeg ->
                            server?.publishFrame(jpeg)
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    image.close()
                }
            }

            try {
                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this,
                    selector,
                    preview,
                    analysis
                )

                statusText.text = if (useFrontCamera) {
                    "Kamera depan aktif"
                } else {
                    "Kamera belakang aktif"
                }
            } catch (e: Exception) {
                statusText.text = "Gagal membuka kamera: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startStreaming() {
        try {
            val newServer = MjpegServer(8080)
            newServer.start()
            server = newServer
            streaming = true

            val ip = getLocalIpAddress()
            addressText.text = "http://$ip:8080"
            statusText.text = "Streaming lokal aktif"
            streamButton.text = "■  HENTIKAN STREAM"
        } catch (e: Exception) {
            statusText.text = "Gagal memulai: ${e.message}"
        }
    }

    private fun stopStreaming() {
        streaming = false
        server?.stop()
        server = null

        if (::addressText.isInitialized) {
            addressText.text = "Alamat kamera: belum aktif"
        }
        if (::statusText.isInitialized) {
            statusText.text = "Streaming dihentikan"
        }
        if (::streamButton.isInitialized) {
            streamButton.text = "▶  MULAI STREAM"
        }
    }

    @Suppress("DEPRECATION")
    private fun getLocalIpAddress(): String {
        return try {
            val wifi = applicationContext.getSystemService(
                Context.WIFI_SERVICE
            ) as WifiManager

            Formatter.formatIpAddress(wifi.connectionInfo.ipAddress)
        } catch (_: Exception) {
            "IP tidak tersedia"
        }
    }

    override fun onDestroy() {
        stopStreaming()
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
