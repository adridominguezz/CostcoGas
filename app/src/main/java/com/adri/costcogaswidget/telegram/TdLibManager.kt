package com.adri.costcogaswidget.telegram

import android.content.Context
import android.util.Log
import com.adri.costcogaswidget.BuildConfig
import com.adri.costcogaswidget.util.PriceParser
import com.adri.costcogaswidget.widget.GasPriceWidgetProvider
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File

/**
 * Thin wrapper around TDLib's [Client] that drives the full login flow and
 * listens for new messages in the configured Costco channel.
 *
 * TDLib requires its Java classes (org.drinkless.tdlib.*) plus the native
 * libtdjni.so to be present - see README.md for where to place them, since
 * there is no official Maven artifact.
 *
 * The Telegram session (encrypted database + files) is stored under
 * `context.filesDir/tdlib` so the user only has to log in once per install.
 */
class TdLibManager(
    private val context: Context,
    private val targetChatId: Long = BuildConfig.TELEGRAM_CHAT_ID,
    private val listener: Listener
) {

    interface Listener {
        fun onWaitingForCode()
        fun onWaitingForPassword()
        fun onAuthorized()
        fun onError(message: String)
        fun onChatsListed(chats: List<Pair<Long, String>>)

        /**
         * The TDLib connection was closed (network drop, the OS suspending
         * the process' networking in Doze, etc.). No further updates will
         * ever arrive on this instance - callers that need to keep
         * listening must dispose() this manager and create a new one.
         */
        fun onClosed()
    }

    private var client: Client? = null
    private var isAuthorized = false

    // Accumulates chat_id -> title while a GetChats debug request is in flight.
    private val pendingChatTitles = LinkedHashMap<Long, String>()

    fun start() {
        if (client != null) return
        client = Client.create(resultHandler, null, null)
    }

    fun dispose() {
        client?.send(TdApi.Close(), {})
        client = null
    }

    fun submitPhoneNumber(phoneNumber: String) {
        client?.send(TdApi.SetAuthenticationPhoneNumber(phoneNumber, null)) { result ->
            handleGenericResult(result)
        }
    }

    fun submitCode(code: String) {
        client?.send(TdApi.CheckAuthenticationCode(code)) { result ->
            handleGenericResult(result)
        }
    }

    fun submitPassword(password: String) {
        client?.send(TdApi.CheckAuthenticationPassword(password)) { result ->
            handleGenericResult(result)
        }
    }

    /** Debug helper: lists the user's main chat list so the target chat_id can be identified. */
    fun listChats() {
        val client = client ?: return
        pendingChatTitles.clear()
        client.send(TdApi.GetChats(null, 200)) { result ->
            when (result) {
                is TdApi.Chats -> {
                    if (result.chatIds.isEmpty()) {
                        listener.onChatsListed(emptyList())
                        return@send
                    }
                    result.chatIds.forEach { chatId ->
                        client.send(TdApi.GetChat(chatId)) { chatResult ->
                            if (chatResult is TdApi.Chat) {
                                synchronized(pendingChatTitles) {
                                    pendingChatTitles[chatId] = chatResult.title
                                    if (pendingChatTitles.size == result.chatIds.size) {
                                        listener.onChatsListed(pendingChatTitles.toList())
                                    }
                                }
                            }
                        }
                    }
                }
                is TdApi.Error -> listener.onError(result.message)
                else -> Unit
            }
        }
    }

    /**
     * TDLib only starts pushing [TdApi.UpdateNewMessage] for a chat once
     * that chat has been loaded into the client's in-memory chat list (e.g.
     * via GetChats/GetChat) - simply being authorized is not enough. Without
     * this, the foreground service would authorize successfully but never
     * receive updates for the target channel, so the widget would never
     * refresh on its own.
     */
    private fun ensureTargetChatIsLoaded() {
        if (targetChatId == 0L) return
        client?.send(TdApi.GetChat(targetChatId)) { result ->
            if (result is TdApi.Error) {
                listener.onError(result.message)
            }
        }
    }

    private fun handleGenericResult(result: TdApi.Object) {
        if (result is TdApi.Error) {
            listener.onError(result.message)
        }
    }

    private val resultHandler = Client.ResultHandler { result ->
        when (result) {
            is TdApi.UpdateAuthorizationState -> onAuthorizationStateUpdated(result.authorizationState)
            is TdApi.UpdateNewMessage -> onNewMessage(result.message)
            else -> Unit
        }
    }

    private fun onAuthorizationStateUpdated(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> setTdlibParameters()
            is TdApi.AuthorizationStateWaitPhoneNumber -> Unit // MainActivity drives this via submitPhoneNumber()
            is TdApi.AuthorizationStateWaitCode -> listener.onWaitingForCode()
            is TdApi.AuthorizationStateWaitPassword -> listener.onWaitingForPassword()
            is TdApi.AuthorizationStateReady -> {
                isAuthorized = true
                ensureTargetChatIsLoaded()
                listener.onAuthorized()
            }
            is TdApi.AuthorizationStateClosed -> {
                isAuthorized = false
                Log.w(TAG, "TDLib authorization closed")
                listener.onClosed()
            }
            else -> Unit
        }
    }

    private fun setTdlibParameters() {
        val dbDirectory = File(context.filesDir, "tdlib").apply { mkdirs() }

        val parameters = TdApi.SetTdlibParameters().apply {
            databaseDirectory = dbDirectory.absolutePath
            useMessageDatabase = true
            useSecretChats = false
            apiId = BuildConfig.TELEGRAM_API_ID
            apiHash = BuildConfig.TELEGRAM_API_HASH
            systemLanguageCode = "es"
            deviceModel = "Android"
            applicationVersion = "1.0"
        }

        client?.send(parameters) { result ->
            if (result is TdApi.Error) {
                listener.onError(result.message)
            }
        }
    }

    private fun onNewMessage(message: TdApi.Message) {
        if (targetChatId == 0L || message.chatId != targetChatId) return

        val content = message.content
        val text = when (content) {
            is TdApi.MessageText -> content.text.text
            else -> null
        } ?: return

        val price = PriceParser.extractPrice(text) ?: return
        GasPriceWidgetProvider.updateAllWidgets(context, price)
    }

    companion object {
        private const val TAG = "TdLibManager"
    }
}
