package chatlink

import arc.*
import arc.util.*
import club.minnced.discord.webhook.external.*
import club.minnced.discord.webhook.send.*
import dev.minn.jda.ktx.messages.*
import mindustry.*
import mindustry.gen.*
import mindustry.net.Administration.*
import net.dv8tion.jda.api.*
import net.dv8tion.jda.api.entities.Message.*
import net.dv8tion.jda.api.entities.channel.concrete.*
import java.util.*


class ChatLink(
	val jda: JDA,
	val webhookClient: JDAWebhookClient,
	val channel: TextChannel,
	val adminLogChannel: TextChannel?,
) {
	init {
		Core.app.addListener(object : ApplicationListener {
			override fun dispose() {
				//Since we are queueing a message and then immediately calling shutdownNow(),
				//this message may not make it through (in the admin log)
				//that's fine, it's not worth making the server wait just to send a message
				ignoreExceptions { webhookClient.close() }
				ignoreExceptions { jda.shutdownNow() }
				ignoreExceptions { jda.httpClient.connectionPool.evictAll() }
				ignoreExceptions { jda.httpClient.dispatcher.executorService.shutdown() }
			}
		})
	}

	companion object {
		val defaultAllowedMentionsW = AllowedMentions().withParseUsers(true)
		val noAllowedMentionsW = AllowedMentions.none()
		val noAllowedMentions = EnumSet.noneOf(MentionType::class.java)
	}

	private val messageRate = Ratekeeper()
	private fun shouldLogMessage(player: Player, message:String, cleanedMessage: String): Boolean {
		if(cleanedMessage.startsWith("/ohno")) return false
		// copypasted from Administration.java
		val resetTime = Config.messageRateLimit.num() * 1000L
		if(resetTime > 0 && Time.timeSinceMillis(player.getInfo().lastMessageTime) < resetTime) {
			//suppress message
			return false
		}
		if(message.equals(player.getInfo().lastSentMessage) && Time.timeSinceMillis(player.getInfo().lastMessageTime) < 1000 * 10) {
			return false
		}
		return messageRate.allow(15000L, 10) //extra check to avoid getting flooded by DDoSes
	}
	private fun shouldPublishMessage(player: Player, cleanedMessage: String): Boolean {
		if(
			cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix()) &&
			//unless it's /t and the mode isn't pvp
			!(cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix() + "t ") && !Vars.state.rules.pvp) &&
			//or unless it's /votekick
			!(cleanedMessage.startsWith(Vars.netServer.clientCommands.getPrefix() + "votekick "))
		) return false;
		var cleanedMessage = cleanedMessage
		Vars.netServer.admins.chatFilters.drop(1).forEach {
			cleanedMessage = it.filter(player, cleanedMessage) ?: return@shouldPublishMessage false
		}
		return true;
	}

	private fun sendServerMessage(message: String) {
		ignoreExceptions {
			sendAdminLogMessage(message)
			sendWebhookMessage("Server", "https://dartn.duckdns.org/Mindustry/alpha.png", message, noAllowedMentionsW)
		}
	}

	private fun sendWebhookMessage(
		username: String?,
		avatarUrl: String?,
		message: String,
		allowedMentions: AllowedMentions,
	) {
		webhookClient.send(
			WebhookMessageBuilder()
				.setUsername(username)
				.setAvatarUrl(avatarUrl)
				.setContent(message)
				.setAllowedMentions(allowedMentions)
				.build()
		)
	}

	fun sendAdminLogMessage(message: String){
		ignoreExceptions {
			if(adminLogChannel == null) return@ignoreExceptions
			adminLogChannel.sendMessage(
				MessageCreate {
					content = message
					allowedMentionTypes = noAllowedMentions
				}
			).queue()
		}
	}
}
