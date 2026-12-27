package id.banyuanyar.martabak94

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.app.ActivityCompat
import java.io.OutputStream
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var web: WebView
    private val adapter: BluetoothAdapter? get() = BluetoothAdapter.getDefaultAdapter()
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript("""
                    (function(){
                      if(document.getElementById('nativePrinterConnect')) return;
                      var b=document.createElement('button');
                      b.id='nativePrinterConnect'; b.className='btn secondary';
                      b.textContent='Hubungkan Printer Bluetooth';
                      b.style.marginTop='10px';
                      b.onclick=function(){ if(window.AndroidPrinter) AndroidPrinter.connectPrinter(); };
                      var settings=document.getElementById('pengaturan');
                      if(settings) settings.querySelector('.panel')?.appendChild(b);
                    })();
                """.trimIndent(), null)
            }
        }
        web.addJavascriptInterface(PrinterBridge(), "AndroidPrinter")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
        requestBtPermission()
    }

    private fun requestBtPermission() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 100)
        }
    }

    inner class PrinterBridge {
        @JavascriptInterface fun connectPrinter() {
            runOnUiThread {
                try {
                    if (Build.VERSION.SDK_INT >= 31 &&
                        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                        requestBtPermission()
                        Toast.makeText(this@MainActivity, "Izinkan akses perangkat Bluetooth lalu coba lagi", Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    val bonded = adapter?.bondedDevices?.toList().orEmpty()
                    if (bonded.isEmpty()) {
                        Toast.makeText(this@MainActivity, "Belum ada printer yang dipasangkan di pengaturan Android", Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    val names = bonded.map { "${it.name ?: "Bluetooth device"} (${it.address})" }.toTypedArray()
                    AlertDialog.Builder(this@MainActivity).setTitle("Pilih printer Bluetooth")
                        .setItems(names) { _, which -> connect(bonded[which]) }.setNegativeButton("Batal", null).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Bluetooth: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        @JavascriptInterface fun printReceipt(text: String) {
            Thread {
                try {
                    val out = output ?: throw IllegalStateException("Hubungkan printer terlebih dahulu")
                    out.write(byteArrayOf(0x1B, 0x40)) // ESC @ initialize
                    out.write(byteArrayOf(0x1B, 0x61, 0x00)) // left align
                    out.write(text.replace("\u00a0", " ").toByteArray(Charsets.UTF_8))
                    out.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                    out.flush()
                    runOnUiThread { Toast.makeText(this@MainActivity, "Perintah cetak dikirim", Toast.LENGTH_SHORT).show() }
                } catch (e: Exception) {
                    runOnUiThread { Toast.makeText(this@MainActivity, "Gagal mencetak: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }.start()
        }
    }

    private fun connect(device: BluetoothDevice) {
        Thread {
            try {
                socket?.close()
                val s = device.createRfcommSocketToServiceRecord(spp)
                adapter?.cancelDiscovery()
                s.connect()
                socket = s
                output = s.outputStream
                runOnUiThread { Toast.makeText(this, "Terhubung ke ${device.name}", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Koneksi gagal: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    override fun onDestroy() {
        try { output?.close(); socket?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
