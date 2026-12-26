package chatlink

import arc.util.*
import club.minnced.discord.webhook.external.*
import mindustry.mod.*
import mindustry.net.Administration.*
import net.dv8tion.jda.api.*
import dev.minn.jda.ktx.events.*
import dev.minn.jda.ktx.jdabuilder.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.dv8tion.jda.api.entities.*
import net.dv8tion.jda.api.entities.channel.concrete.*
import net.dv8tion.jda.api.events.session.*
import net.dv8tion.jda.api.requests.*
import kotlin.time.Duration.Companion.seconds

val channelId = Config("channelId", "ID of the Discord channel to link to the server.", "");
val token = Config("discordToken", "Discord bot token.", "");
val webhookUrl = Config("webhookUrl", "Webhook to send messages through.", "");
val adminLogChannelId = Config("adminLogChannelId", "ID of the admin log channel. Messages here will contain player names and UUIDs, and server commands.", "");

class ChatLink(
    val jda: JDA,
    val webhookClient: JDAWebhookClient,
    val channel: TextChannel,
    val adminLogChannel: TextChannel?,
) {
    init {
        
    }
}

@Throws(IllegalArgumentException::class)
suspend fun tryInit(): ChatLink {
    require(!token.isDefault) { "Discord bot token not configured" }
    require(!channelId.isDefault) { "Discord channel ID not configured" }
    require(!webhookUrl.isDefault) { "Discord webhook not configured" }
    val jda = light(token.string()) {
        enableIntents(GatewayIntent.MESSAGE_CONTENT)
        setActivity(Activity.playing("on the Fish Mindustry servers"))
    }
    val webhookClient = JDAWebhookClient.withUrl(webhookUrl.string())
    jda.await<ReadyEvent>()
    val channel = jda.getTextChannelById(channelId.string()) ?: throw IllegalArgumentException("Configured discord channel ${channelId.string()} not found.")
    val adminLogChannel = if(adminLogChannelId.isDefault) null else jda.getTextChannelById(adminLogChannelId.string()) ?: run {
        Log.err("Configured admin log channel ${adminLogChannelId.string()} not found.")
        null
    }
    return ChatLink(jda, webhookClient, channel, adminLogChannel)
}

suspend fun setup(){
    try {
        ChatLink.tryInit()
        return
    } catch(err: IllegalArgumentException){
	    Log.err(err.message)
		}
    while(true){
        delay(5.seconds)
        try {
            ChatLink.tryInit()
            return
        } catch (_: IllegalArgumentException) {}
    }
}

class ChatLinkPlugin : Plugin(){
    init {
        CoroutineScope(Dispatchers.IO).launch { setup() }
    }
}
