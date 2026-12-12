package com.afdal.droidcam

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF100D1C.toInt())
        }

        val title = TextView(this).apply {
            text = "AFDAL DROIDCAM"
            textSize = 25f
            setTextColor(-1)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "WIRELESS CAMERA • LOCAL NETWORK"
            textSize = 12f
            setTextColor(0xFFA78BFA.toInt())
            gravity = Gravity.CENTER
        }

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }

        statusText = TextView(this).apply {
            text = "Menyiapkan kamera..."
            textSize = 14f
            setTextColor(-1)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 8)
        }

        addressText = TextView(this).apply {
            text = "Alamat kamera: belum aktif"
            textSize = 13f
            setTextColor(0xFFA78BFA.toInt())
            gravity = Gravity.CENTER
            setPadding(8, 4, 8, 12)
        }

        val switchButton = Button(this).apply {
            text = "GANTI KAMERA"
            setOnClickListener {
                useFrontCamera = !useFrontCamera
                startCamera()
            }
        }

        streamButton = Button(this).apply {
            text = "MULAI STREAMING"
            setOnClickListener {
                if (streaming) stopStreaming() else startStreaming()
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(
            previewView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                setMargins(0, 20, 0, 8)
            }
        )
        root.addView(statusText)
        root.addView(addressText)
        root.addView(switchButton)
        root.addView(streamButton)

        setContentView(root)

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
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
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
                statusText.text =
                    if (useFrontCamera) "Kamera depan aktif"
                    else "Kamera belakang aktif"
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
            addressText.text = "Buka di laptop: http://$ip:8080"
            statusText.text = "Streaming lokal aktif"
            streamButton.text = "HENTIKAN STREAMING"
        } catch (e: Exception) {
            statusText.text = "Gagal memulai: ${e.message}"
        }
    }

    private fun stopStreaming() {
        streaming = false
        server?.stop()
        server = null
        addressText.text = "Alamat kamera: belum aktif"
        statusText.text = "Streaming dihentikan"
        streamButton.text = "MULAI STREAMING"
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
