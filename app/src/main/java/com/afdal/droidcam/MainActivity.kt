package com.afdal.droidcam

import android.Manifest
import android.app.AlertDialog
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
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val bg = Color.rgb(11, 18, 32)
    private val panel = Color.rgb(17, 29, 48)
    private val accentBlue = Color.rgb(59, 130, 246)
    private val white = Color.WHITE
    private val muted = Color.rgb(148, 163, 184)

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var addressText: TextView
    private lateinit var streamButton: Button

    private var cameraProvider: ProcessCameraProvider? = null
    private var useFrontCamera = false
    private var streaming = false
    private var startingStreaming = false
    private var server: MjpegServer? = null
    private var streamToken: String? = null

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
            includeFontPadding = false
            if (bold) setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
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
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = 0.01f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            minHeight = dp(48)
            minimumHeight = dp(48)
            minWidth = 0
            setTextColor(if (primary) Color.WHITE else accentBlue)
            background = rounded(
                if (primary) accentBlue else Color.rgb(30, 43, 64),
                12
            )
            elevation = dp(1).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { action() }
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panel, 16).apply {
                setStroke(dp(1), Color.rgb(35, 52, 76))
            }
            setPadding(dp(17), dp(16), dp(17), dp(16))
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
            setTextColor(accentBlue)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(30, 58, 95), 15)
        }
        header.addView(
            logo,
            LinearLayout.LayoutParams(dp(52), dp(52))
        )

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brand.addView(makeText("DROIDCAM", 22f, white, true))
        val subtitle = makeText(
            "WIRELESS CAMERA FOR DESKTOP",
            10f,
            muted
        )
        subtitle.setPadding(0, dp(4), 0, 0)
        brand.addView(subtitle)

        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        addSpace(root, 22)

        // CONNECTION STATUS
        val connection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.rgb(21, 38, 61), 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        connection.addView(makeText("●", 13f, accentBlue, true))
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
        connection.addView(makeText("READY", 11f, accentBlue, true))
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
        previewHeader.addView(makeText("● CAMERA", 11f, accentBlue, true))
        previewCard.addView(previewHeader)
        addSpace(previewCard, 13)

        val previewFrame = FrameLayout(this).apply {
            background = rounded(Color.rgb(5, 10, 20), 16)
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
            text = " LIVE "
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = rounded(accentBlue, 20)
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
                dp(250)
            )
        )

        addSpace(previewCard, 12)
        statusText = makeText("Menyiapkan kamera...", 13f, muted)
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
            LinearLayout.LayoutParams(0, dp(52), 0.85f).apply {
                rightMargin = dp(6)
            }
        )

        streamButton = makeButton("▶  MULAI STREAM", true) {
            if (streaming || startingStreaming) {
                stopStreaming()
            } else {
                startStreaming()
            }
        }

        actionRow.addView(
            streamButton,
            LinearLayout.LayoutParams(0, dp(52), 1.15f).apply {
                leftMargin = dp(6)
            }
        )
        root.addView(actionRow)

        addSpace(root, 18)

        // CAMERA INFORMATION
        val infoCard = makeCard()
        infoCard.addView(makeText("CAMERA INFORMATION", 12f, accentBlue, true))
        addSpace(infoCard, 13)

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun infoTile(title: String, value: String): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Color.rgb(28, 43, 64), 13)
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
        networkCard.addView(makeText("LAPTOP CONNECTION", 12f, accentBlue, true))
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

        // USER GUIDE
        val guideCard = makeCard()
        guideCard.addView(makeText("PANDUAN PENGGUNAAN", 13f, accentBlue, true))
        addSpace(guideCard, 8)
        guideCard.addView(
            makeText(
                "Pelajari cara menghubungkan kamera HP ke laptop dan menggunakan OBS Virtual Camera.",
                12f,
                muted
            )
        )
        addSpace(guideCard, 12)
        guideCard.addView(
            makeButton("BUKA PANDUAN LENGKAP  →", true) {
                showGuide()
            }
        )
        addCard(root, guideCard, 14)

        addSpace(root, 10)
        val footer = makeText(
            "SIMPLE  •  POWERFUL  •  WIRELESS\nDeveloper Afdal 2026",
            11f,
            muted
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        root.addView(footer)

        scroll.addView(
            root,
            ViewGroup.LayoutParams(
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


    private fun showGuide() {
        val guide = """
DROIDCAM — PANDUAN LENGKAP

A. PERSIAPAN
1. Instal dan buka DroidCam di HP.
2. Izinkan akses kamera ketika diminta.
3. Pastikan preview kamera tampil.
4. HP dan laptop harus terhubung ke jaringan lokal yang sama.

B. MENGHUBUNGKAN HP KE LAPTOP
1. Jika memakai hotspot HP:
   - Aktifkan hotspot di HP.
   - Hubungkan laptop ke hotspot HP tersebut.
   - Biarkan DroidCam tetap terbuka di HP.

2. Jika memakai Wi-Fi router:
   - Hubungkan HP dan laptop ke Wi-Fi yang sama.
   - Pastikan keduanya berada di jaringan lokal yang saling dapat berkomunikasi.

3. Kembali ke DroidCam.
4. Tekan MULAI STREAM.
5. Lihat alamat yang muncul pada bagian LAPTOP CONNECTION.
   Contoh: http://192.168.1.10:8080
6. Ketik alamat tersebut di browser laptop.
7. Jika video tampil, koneksi kamera berhasil.

PENTING:
Alamat IP contoh di atas bukan alamat tetap.
Gunakan alamat yang benar-benar muncul di DroidCam.
Jangan menutup aplikasi atau menghentikan stream saat digunakan.

C. MENGGUNAKAN OBS STUDIO
1. Instal OBS Studio di laptop dari situs resmi:
   https://obsproject.com/
2. Buka OBS Studio.
3. Buat scene baru.
4. Pada Sources, tekan tombol +.
5. Pilih Browser.
6. Beri nama DroidCam HP.
7. Masukkan alamat stream dari DroidCam pada kolom URL.
8. Atur ukuran tampilan, misalnya 1280 x 720.
9. Tekan OK.
10. Pastikan gambar kamera HP muncul di preview OBS.

Jika Browser Source tidak menampilkan video:
- Pastikan stream DroidCam masih aktif.
- Tes alamatnya kembali di browser laptop.
- Periksa firewall laptop dan jaringan Wi-Fi.
- Pastikan jaringan tidak mengaktifkan client isolation.

D. AGAR BISA DIPAKAI DI APLIKASI LAIN
1. Pastikan gambar DroidCam sudah tampil di OBS.
2. Di OBS, buka menu Controls.
3. Klik Start Virtual Camera.
4. Buka aplikasi tujuan, misalnya Zoom atau aplikasi meeting.
5. Masuk ke pengaturan Video atau Camera.
6. Pilih OBS Virtual Camera sebagai perangkat kamera.
7. Lihat preview kamera di aplikasi tersebut.

CATATAN:
OBS Virtual Camera adalah perangkat kamera virtual di laptop.
Jadi aplikasi tujuan harus mendukung pemilihan kamera virtual.
Browser yang hanya membuka alamat stream belum otomatis
membuat kamera HP menjadi kamera sistem.

E. JIKA TIDAK TERHUBUNG
- Pastikan HP dan laptop berada pada jaringan yang sama.
- Periksa alamat IP di DroidCam.
- Pastikan tombol stream menunjukkan kondisi aktif.
- Coba matikan sementara VPN pada kedua perangkat.
- Periksa izin jaringan dan firewall laptop.
- Coba hentikan lalu mulai kembali stream.
- Jika hotspot HP tidak mengizinkan komunikasi antarperangkat,
  gunakan jaringan Wi-Fi lain yang mendukung komunikasi lokal.

F. MENGHENTIKAN PENGGUNAAN
1. Matikan Virtual Camera di OBS jika sudah selesai.
2. Hentikan stream di DroidCam.
3. Tutup OBS jika tidak digunakan.

DROIDCAM
Developer Afdal 2026
        """.trimIndent()

        val content = TextView(this).apply {
            text = guide
            textSize = 14f
            setTextColor(white)
            setLineSpacing(dp(5).toFloat(), 1f)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }

        val scroll = ScrollView(this).apply {
            addView(
                content,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("DROIDCAM • PANDUAN")
            .setView(scroll)
            .setPositiveButton("MENGERTI", null)
            .create()

        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(
                android.R.color.black
            )

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(accentBlue)

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .isAllCaps = true

        }

        dialog.show()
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
        if (streaming || startingStreaming) return

        val token = UUID.randomUUID().toString().replace("-", "")
        val newServer = MjpegServer(
            port = 8080,
            accessToken = token
        )

        startingStreaming = true
        streaming = false
        server = newServer
        streamToken = token

        addressText.text = "Menyiapkan alamat kamera..."
        statusText.text = "Sedang menyiapkan server lokal..."
        streamButton.text = "✕  BATALKAN"

        try {
            newServer.start { started, error ->
                runOnUiThread {
                    if (server !== newServer) return@runOnUiThread

                    if (started) {
                        if (!startingStreaming) return@runOnUiThread

                        startingStreaming = false
                        streaming = true

                        val ip = getLocalIpAddress()
                        addressText.text = "http://$ip:8080/?token=$token"
                        statusText.text =
                            "Streaming lokal aktif • Akses terlindungi"
                        streamButton.text = "■  HENTIKAN STREAM"
                    } else {
                        if (!startingStreaming && !streaming) {
                            return@runOnUiThread
                        }

                        stopStreaming()
                        statusText.text =
                            "Gagal memulai server: ${error ?: "Kesalahan tidak diketahui"}"
                    }
                }
            }
        } catch (e: Exception) {
            if (server === newServer) {
                stopStreaming()
                statusText.text = "Gagal memulai: ${e.message}"
            }
        }
    }

    private fun stopStreaming() {
        startingStreaming = false
        streaming = false

        server?.stop()
        server = null
        streamToken = null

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

    override fun onStop() {
        stopStreaming()
        super.onStop()
    }

    override fun onDestroy() {
        stopStreaming()
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
