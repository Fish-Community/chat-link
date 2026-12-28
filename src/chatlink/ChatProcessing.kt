package chatlink

import arc.util.*
import mindustry.content.*
import mindustry.core.UI
import mindustry.gen.*
import java.util.stream.*


private val namePrefixMapping = hashMapOf(
	Iconc.ok to "✔️", //active
	Iconc.add to "➕", //trusted
	Iconc.hammer to "🔨", //mod
	Iconc.admin to "🛠️", //admin
	Iconc.terminal to "🖥️", //console
	Iconc.eye to "\uD83D\uDC41\uFE0F", //manager
	'π' to "π", //pi
	Iconc.logic to "⚙", //dev
	Iconc.star to "⭐", //fish member
	Iconc.paste to "🗺️", //map analyst
	Iconc.planet to "🧭", //map expert
);

private val iconMapping by lazy { hashMapOf(
	Items.copper.emojiChar().toChar() to "<:copper:770045449603645492>"
) };

fun escapeTextDiscord(text: String):String {
	//backslash spam!
	return text.replace("([\\\\*_~`|:<])".toRegex(), "\\\\$1")
}

private fun applyMapping(mapping: Map<Char, String>, text: String):String {
	return text.codePoints().flatMap { mapping[it.toChar()]?.codePoints() ?: IntStream.of(it) }.collect(
		::StringBuilder,
		StringBuilder::appendCodePoint,
		StringBuilder::append
	).toString()
}

fun removeFoosChars(text:String) = text.replace("[\\u0F80-\\u107F]{2}$".toRegex(), "")

/** Formats a mindustry name for placement in a Discord message. */
fun nameToDiscordMessage(name: String) = applyMapping(namePrefixMapping, escapeTextDiscord(name))

/** Formats a mindustry name for placement in a Discord display name. */
fun nameToDiscordName(name: String) = applyMapping(namePrefixMapping, name)

/** Formats a cleaned mindustry message for placement in a Discord message. */
fun messageToDiscord(text: String) = applyMapping(iconMapping, escapeTextDiscord(Strings.stripColors(text)))

/** Formats a discord or mindustry message for console. */
fun messageToConsole(text: String) = text
		.replace("\u001B", "\uFFFD") //ansi control codes, no thanks
		.replace("&", "&\u001D") //arc color codes, deactivate them by adding a non-printing character

/** Formats a message from Discord for placement in a Mindustry message. */
fun messageToMindustry(text: String) = UI.formatIcons(text)
//allow color tags


