package com.adri.costcogaswidget

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import com.adri.costcogaswidget.databinding.ActivityMainBinding
import com.adri.costcogaswidget.telegram.TdLibManager
import com.adri.costcogaswidget.telegram.TelegramForegroundService

/**
 * Telegram login screen + service controls.
 *
 * Drives TDLib's authentication state machine (phone -> code -> optional
 * 2FA password -> ready) through [TdLibManager], then lets the user start
 * the foreground service that keeps listening for the Costco channel
 * message in the background.
 *
 * Also exposes a debug "list chats" tool so the target channel's chat_id
 * can be found without digging through Logcat.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var tdLibManager: TdLibManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupTdLibManager()
        setupListeners()
    }

    private fun setupTdLibManager() {
        tdLibManager = TdLibManager(applicationContext, listener = object : TdLibManager.Listener {
            override fun onWaitingForPhoneNumber() {
                runOnUiThread {
                    setStatus(getString(R.string.status_waiting_phone))
                    binding.btnSendCode.isEnabled = true
                }
            }

            override fun onWaitingForCode() {
                runOnUiThread {
                    setStatus(getString(R.string.status_waiting_code))
                    binding.layoutPassword.visibility = android.view.View.GONE
                    binding.btnVerifyPassword.visibility = android.view.View.GONE
                }
            }

            override fun onWaitingForPassword() {
                runOnUiThread {
                    setStatus(getString(R.string.status_waiting_password))
                    binding.layoutPassword.visibility = android.view.View.VISIBLE
                    binding.btnVerifyPassword.visibility = android.view.View.VISIBLE
                }
            }

            override fun onAuthorized() {
                runOnUiThread {
                    setStatus(getString(R.string.status_ready))
                    hideLoginUi()
                }
            }

            override fun onError(message: String) {
                runOnUiThread { setStatus(getString(R.string.status_error, message)) }
            }

            override fun onChatsListed(chats: List<Pair<Long, String>>) {
                runOnUiThread {
                    binding.textChats.text = chats.joinToString(separator = "\n") { (id, title) ->
                        "$id  ->  $title"
                    }.ifEmpty { "(sin chats)" }
                }
            }

            override fun onClosed() {
                // The background TelegramForegroundService owns reconnection;
                // this login-flow instance is short-lived and tied to the Activity.
            }
        }).also { it.start() }
    }

    @SuppressLint("BatteryLife")
    private fun setupListeners() {
        binding.btnSendCode.setOnClickListener {
            val phone = binding.editPhone.text?.toString().orEmpty()
            if (phone.isNotBlank()) {
                tdLibManager?.submitPhoneNumber(phone)
            }
        }

        binding.btnVerifyCode.setOnClickListener {
            val code = binding.editCode.text?.toString().orEmpty()
            if (code.isNotBlank()) {
                tdLibManager?.submitCode(code)
            }
        }

        binding.btnVerifyPassword.setOnClickListener {
            val password = binding.editPassword.text?.toString().orEmpty()
            if (password.isNotBlank()) {
                tdLibManager?.submitPassword(password)
            }
        }

        binding.btnStartService.setOnClickListener {
            startForegroundService(Intent(this, TelegramForegroundService::class.java))
            setStatus(getString(R.string.status_service_running))
        }

        binding.btnStopService.setOnClickListener {
            stopService(Intent(this, TelegramForegroundService::class.java))
            setStatus(getString(R.string.status_idle))
        }

        binding.btnIgnoreBatteryOptimizations.setOnClickListener {
            requestIgnoreBatteryOptimizations()
        }

        binding.btnListChats.setOnClickListener {
            tdLibManager?.listChats()
        }
    }

    /**
     * Many OEMs (Xiaomi/MIUI, Huawei/EMUI, etc.) apply their own aggressive
     * background-kill policies on top of stock Android's battery
     * optimizations. Asking the user to exclude the app from Android's
     * standard Doze/App Standby restrictions is the one thing we can do
     * from a single, documented API; OEM-specific "autostart"/"protected
     * apps" screens still need to be enabled manually (see README).
     */
    private fun requestIgnoreBatteryOptimizations() {
        val packageName = packageName
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !powerManager.isIgnoringBatteryOptimizations(packageName)
        ) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }
    }

    private fun setStatus(text: String) {
        binding.textStatus.text = text
    }

    /**
     * Called once TDLib confirms the session is authorized - covers both a
     * fresh login and an app restart that reuses an already-authenticated
     * session, where the phone/code fields would otherwise stay visible and
     * could be resubmitted, which TDLib rejects since it's no longer waiting
     * for a phone number at that point.
     */
    private fun hideLoginUi() {
        binding.layoutPhone.visibility = android.view.View.GONE
        binding.btnSendCode.visibility = android.view.View.GONE
        binding.layoutCode.visibility = android.view.View.GONE
        binding.btnVerifyCode.visibility = android.view.View.GONE
        binding.layoutPassword.visibility = android.view.View.GONE
        binding.btnVerifyPassword.visibility = android.view.View.GONE
    }

    override fun onDestroy() {
        // Only dispose the login-flow client; if the foreground service is
        // running it owns its own independent TdLibManager/session.
        tdLibManager?.dispose()
        super.onDestroy()
    }
}
