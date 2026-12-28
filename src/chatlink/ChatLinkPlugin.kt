package chatlink

import arc.util.*
import club.minnced.discord.webhook.external.*
import mindustry.mod.*
import mindustry.net.Administration.*
import dev.minn.jda.ktx.events.*
import dev.minn.jda.ktx.jdabuilder.default as jdabuilderDefault
import kotlinx.coroutines.*
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.*
import net.dv8tion.jda.api.events.session.*
import net.dv8tion.jda.api.requests.*
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

val channelId = Config("channelId", "ID of the Discord channel to link to the server.", "");
val token = Config("discordToken", "Discord bot token.", "");
val webhookUrl = Config("webhookUrl", "Webhook to send messages through.", "");
val adminLogChannelId = Config("adminLogChannelId", "ID of the admin log channel. Messages here will contain player names and UUIDs, and server commands.", "");
val mindustryAssetsUrl = Config("mindustryAssetsUrl", "Base URL for a website hosting Mindustry's assets. Should end in a slash.", "https://fish-community.github.io/mindustry-assets/")
val serverAvatarUrl = Config("serverAvatarUrl", "Image to use for the avatar for \"server\" messages.", "https://raw.githubusercontent.com/Fish-Community/.github/main/branding/fish-logo.png")

var _jda: JDA? = null
var prevToken: String? = null

@Throws(IllegalArgumentException::class)
suspend fun tryInit(): ChatLink {
    require(!token.isDefault) { "Discord bot token not configured" }
    require(!channelId.isDefault) { "Discord channel ID not configured" }
    require(!webhookUrl.isDefault) { "Discord webhook not configured" }
    return coroutineScope {
        if(_jda != null && prevToken != token.string()){
            //Reset the JDA if the token changed, or if it was not initialized before
            val toShutdown = _jda!!
            launch { ignoreExceptions { toShutdown.shutdownNow() } }
            _jda = null
        }
        val jdaTask = async {
            _jda = _jda ?: jdabuilderDefault(token.string()) {
                enableIntents(GatewayIntent.MESSAGE_CONTENT)
                setActivity(Activity.playing("on the Fish Mindustry servers"))
            }
            val jda = _jda!!
            jda.awaitReady()
        }
        val webhookClient = async {
            JDAWebhookClient.withUrl(webhookUrl.string())
        }
        val jda = jdaTask.await()
        val channel = jda.getTextChannelById(channelId.string()) ?: throw IllegalArgumentException("Configured discord channel ${channelId.string()} not found.")
        val adminLogChannel = if(adminLogChannelId.isDefault) null else jda.getTextChannelById(adminLogChannelId.string()) ?: run {
            Log.err("Configured admin log channel ${adminLogChannelId.string()} not found.")
            null
        }
        ChatLink(jda, webhookClient.await(), channel, adminLogChannel)
    }
}

suspend fun setup(): ChatLink {
    try {
        return tryInit()
    } catch(err: IllegalArgumentException){
	    Log.err(err.message)
		}
    while(true){
        delay(5.seconds)
        try {
            return tryInit()
        } catch (_: IllegalArgumentException) {}
    }
}
suspend fun downloadAssets(){
    try {
        loadBlockColors()
        return
    } catch(err: IllegalArgumentException){
        Log.err(err.message)
    }
    while(true){
        delay(30.minutes)
        try {
            loadBlockColors()
            return
        } catch (_: IllegalArgumentException) {}
    }
}

class ChatLinkPlugin : Plugin(){
    init {
        Log.info("chat-link loaded")
        CoroutineScope(Dispatchers.Default).launch {
            setup()
            downloadAssets()
        }
    }
}
