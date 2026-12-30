package com.example.frpfix

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {

    private lateinit var statusTextView: TextView
    private var isExecuting = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread {
            checkPermissionAndExecute()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread {
            showError("Shizuku 服務已斷開連接。\n\n點擊螢幕重試")
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    executeFrpFix()
                } else {
                    showError("Shizuku 授權被拒絕。\n\n點擊螢幕重試")
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        statusTextView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            val paddingPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                24f,
                resources.displayMetrics
            ).toInt()
            setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
            text = "正在連接 Shizuku..."
            setOnClickListener {
                if (!isExecuting) {
                    checkPermissionAndExecute()
                }
            }
        }
        setContentView(statusTextView)

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        checkPermissionAndExecute()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
    }

    private fun checkPermissionAndExecute() {
        if (isExecuting) return

        if (!Shizuku.pingBinder()) {
            showError("Shizuku 未啟動或未連接，請先啟動 Shizuku。\n\n點擊螢幕重試")
            return
        }

        if (Shizuku.isPreV11()) {
            showError("不支援舊版 Shizuku (Pre-v11)。\n\n點擊螢幕重試")
            return
        }

        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            executeFrpFix()
        } else {
            statusTextView.text = "正在請求 Shizuku 權限..."
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        }
    }

    private fun executeFrpFix() {
        if (isExecuting) return
        isExecuting = true
        statusTextView.text = "正在執行命令..."

        Thread {
            try {
                val command = "settings put global secure_frp_mode 0 && settings get global secure_frp_mode"
                val newProcessMethod = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                ).apply { isAccessible = true }
                val process = newProcessMethod.invoke(
                    null,
                    arrayOf("sh", "-c", command),
                    null,
                    null
                ) as Process

                val stdout = BufferedReader(InputStreamReader(process.inputStream)).use {
                    it.readText().trim()
                }
                val stderr = BufferedReader(InputStreamReader(process.errorStream)).use {
                    it.readText().trim()
                }
                val exitCode = process.waitFor()

                runOnUiThread {
                    isExecuting = false
                    if (exitCode == 0 && stdout == "0") {
                        statusTextView.text = "執行成功：secure_frp_mode = 0"
                        Toast.makeText(this, "成功：secure_frp_mode 已設為 0", Toast.LENGTH_SHORT).show()
                        Handler(Looper.getMainLooper()).postDelayed({
                            finish()
                        }, 800L)
                    } else {
                        val errorMsg = buildString {
                            append("執行失敗 (exitCode=$exitCode)")
                            if (stdout.isNotEmpty()) append("\n輸出: $stdout")
                            if (stderr.isNotEmpty()) append("\n錯誤: $stderr")
                            append("\n\n點擊螢幕重試")
                        }
                        Toast.makeText(this, "執行失敗", Toast.LENGTH_SHORT).show()
                        showError(errorMsg)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isExecuting = false
                    Toast.makeText(this, "執行異常", Toast.LENGTH_SHORT).show()
                    showError("執行異常：${e.message ?: e.javaClass.simpleName}\n\n點擊螢幕重試")
                }
            }
        }.start()
    }

    private fun showError(message: String) {
        statusTextView.text = message
    }

    companion object {
        private const val REQUEST_CODE_SHIZUKU = 1001
    }
}
