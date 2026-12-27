package chatlink

import club.minnced.discord.webhook.external.JDAWebhookClient
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel

class ChatLink(
	val jda: JDA,
	val webhookClient: JDAWebhookClient,
	val channel: TextChannel,
	val adminLogChannel: TextChannel?,
) {
	init {

	}
}
