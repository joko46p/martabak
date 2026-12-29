package id.banyuanyar.martabak94

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.app.ActivityCompat
import java.io.OutputStream
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var pendingFileChooser: ValueCallback<Array<Uri>>? = null
    private val backupPickerRequestCode = 4102
    private val adapter: BluetoothAdapter? get() = BluetoothAdapter.getDefaultAdapter()
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                pendingFileChooser?.onReceiveValue(null)
                pendingFileChooser = filePathCallback
                return try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/json", "text/plain", "*/*"))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivityForResult(intent, backupPickerRequestCode)
                    true
                } catch (e: Exception) {
                    pendingFileChooser?.onReceiveValue(null)
                    pendingFileChooser = null
                    Toast.makeText(this@MainActivity, "Tidak dapat membuka pemilih file: ${e.message}", Toast.LENGTH_LONG).show()
                    false
                }
            }
        }
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(PrinterBridge(), "AndroidPrinter")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
        requestBtPermission()
    }

    @Deprecated("Deprecated in Android API; kept for WebView file chooser compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == backupPickerRequestCode) {
            val callback = pendingFileChooser
            pendingFileChooser = null
            val result = if (resultCode == RESULT_OK && data?.data != null) arrayOf(data.data!!) else null
            callback?.onReceiveValue(result)
        }
    }

    private fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestBtPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            val missing = arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isNotEmpty()) {
                ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
            }
        } else if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 100)
        }
    }

    private fun notifyPrinterStatus(connected: Boolean, message: String = "") {
        runOnUiThread {
            val safeMessage = message.replace("\\", "\\\\").replace("'", "\\'")
            web.evaluateJavascript(
                "if(window.setPrinterConnectionStatus){window.setPrinterConnectionStatus($connected, '$safeMessage');}",
                null
            )
        }
    }

    inner class PrinterBridge {
        @JavascriptInterface fun saveBackup(json: String) {
            Thread {
                try {
                    if (Build.VERSION.SDK_INT < 29) {
                        throw IllegalStateException("Backup otomatis ke Downloads memerlukan Android 10 atau lebih baru. Gunakan backup JSON manual.")
                    }
                    val resolver = contentResolver
                    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val fileName = "MBB94_backup_latest.json"
                    val relativePath = Environment.DIRECTORY_DOWNLOADS + "/MBB94_Backups/"
                    val projection = arrayOf(android.provider.MediaStore.MediaColumns._ID)
                    val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
                    val args = arrayOf(fileName, relativePath)
                    var existing: android.net.Uri? = null
                    resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val id = cursor.getLong(cursor.getColumnIndexOrThrow(android.provider.MediaStore.MediaColumns._ID))
                            existing = android.content.ContentUris.withAppendedId(collection, id)
                        }
                    }
                    val uri = existing ?: resolver.insert(collection, ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    }) ?: throw IllegalStateException("Tidak dapat membuat file backup")
                    resolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) }
                        ?: throw IllegalStateException("Tidak dapat menulis file backup")
                } catch (e: Exception) {
                    android.util.Log.e("MBB94Backup", "Auto backup gagal", e)
                }
            }.start()
        }

        @JavascriptInterface fun exportCsv(csv: String, fileName: String) {
            Thread {
                try {
                    if (Build.VERSION.SDK_INT < 29) {
                        throw IllegalStateException("Ekspor CSV langsung ke Downloads memerlukan Android 10 atau lebih baru.")
                    }
                    val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .let { if (it.endsWith(".csv")) it else "$it.csv" }
                    val resolver = contentResolver
                    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val relativePath = Environment.DIRECTORY_DOWNLOADS + "/MBB94_Export/"
                    val projection = arrayOf(MediaStore.MediaColumns._ID)
                    val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
                    val args = arrayOf(safeName, relativePath)
                    var existing: android.net.Uri? = null
                    resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                            existing = android.content.ContentUris.withAppendedId(collection, id)
                        }
                    }
                    val uri = existing ?: resolver.insert(collection, ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    }) ?: throw IllegalStateException("Android tidak dapat membuat file CSV di Downloads")
                    resolver.openOutputStream(uri, "wt")?.use { stream ->
                        stream.write(csv.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: throw IllegalStateException("Gagal membuka file CSV untuk ditulis")
                    runOnUiThread {
                        web.evaluateJavascript("if(window.onNativeCsvExportResult){window.onNativeCsvExportResult(true, '${safeName}', 'Download/MBB94_Export');}", null)
                    }
                } catch (e: Exception) {
                    val msg = (e.message ?: e.javaClass.simpleName).replace("\\", "\\\\").replace("'", "\\'").replace("\\n", " ")
                    runOnUiThread {
                        web.evaluateJavascript("if(window.onNativeCsvExportResult){window.onNativeCsvExportResult(false, '', '${msg}');}", null)
                    }
                }
            }.start()
        }

        @JavascriptInterface fun isPrinterConnected(): Boolean {
            return socket?.isConnected == true && output != null
        }

        @JavascriptInterface fun connectPrinter() {
            runOnUiThread {
                try {
                    if (!hasBluetoothPermissions()) {
                        requestBtPermission()
                        Toast.makeText(this@MainActivity, "Izinkan Perangkat di sekitar dan Bluetooth Scan, lalu tekan Hubungkan Printer lagi.", Toast.LENGTH_LONG).show()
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
                    val activeSocket = socket
                    val out = output
                    if (activeSocket == null || !activeSocket.isConnected || out == null) {
                        throw IllegalStateException("Printer belum terhubung. Hubungkan ulang printer.")
                    }
                    synchronized(this@MainActivity) {
                        // ESC/POS initialize, left align, default font and code page.
                        out.write(byteArrayOf(0x1B, 0x40))
                        out.write(byteArrayOf(0x1B, 0x61, 0x00))
                        out.write(byteArrayOf(0x1B, 0x4D, 0x00))
                        out.write(byteArrayOf(0x1B, 0x74, 0x00))
                        // Keep the receipt within the 58 mm paper width (about 32 columns).
                        val normalized = text
                            .replace("\r\n", "\n")
                            .replace('\r', '\n')
                            .replace('\u00a0', ' ')
                            .replace(Regex("[ \\t]+\\n"), "\n")
                            .trim()
                        val lines = normalized.split('\n').flatMap { line ->
                            if (line.isEmpty()) listOf("")
                            else line.chunked(32)
                        }
                        val safeText = lines.joinToString("\n") { line ->
                            line.map { ch -> if (ch.code in 32..126 || ch == '\n') ch else '?' }.joinToString("")
                        }
                        out.write(safeText.toByteArray(Charsets.US_ASCII))
                        out.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                        out.flush()
                    }
                    runOnUiThread {
                        notifyPrinterStatus(true, "Nota berhasil dikirim")
                        Toast.makeText(this@MainActivity, "Nota berhasil dikirim ke printer", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    notifyPrinterStatus(socket?.isConnected == true, e.message ?: "Gagal mencetak")
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Gagal mencetak: ${e.javaClass.simpleName}: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

        @JavascriptInterface fun testPrint() {
            printReceipt(
                "MARTABAK BANGKA\\nBANYUANYAR 94\\nTES PRINTER BLUETOOTH\\nKertas thermal 58 mm\\n\\nJika tulisan ini tercetak, koneksi ESC/POS berhasil."
            )
        }
    }

    private fun connect(device: BluetoothDevice) {
        Thread {
            try {
                try { socket?.close() } catch (_: Exception) {}
                output = null
                socket = null
                adapter?.cancelDiscovery()

                var connectedSocket: BluetoothSocket? = null
                var secureError: Exception? = null

                // First try the standard secure SPP connection.
                try {
                    val secure = device.createRfcommSocketToServiceRecord(spp)
                    secure.connect()
                    connectedSocket = secure
                } catch (e: Exception) {
                    secureError = e
                    try { socket?.close() } catch (_: Exception) {}
                    // Some small ESC/POS printers expose SPP without secure pairing.
                    val insecure = device.createInsecureRfcommSocketToServiceRecord(spp)
                    insecure.connect()
                    connectedSocket = insecure
                }

                socket = connectedSocket
                output = connectedSocket?.outputStream
                notifyPrinterStatus(true, "Terhubung ke ${device.name}")
                runOnUiThread {
                    Toast.makeText(this, "Terhubung ke ${device.name}. Silakan lakukan tes cetak.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                socket = null
                output = null
                notifyPrinterStatus(false, e.message ?: "Koneksi gagal")
                runOnUiThread {
                    val detail = e.message ?: e.javaClass.simpleName
                    Toast.makeText(this, "Koneksi printer gagal: $detail", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onDestroy() {
        try { output?.close(); socket?.close() } catch (_: Exception) {}
        socket = null
        output = null
        notifyPrinterStatus(false, "Aplikasi ditutup")
        super.onDestroy()
    }
}
