package chatlink

import kotlin.time.Duration

fun <R>ignoreExceptions(fn: () -> R){
	try {
		val _ = fn()
	} catch(e: Exception){
		// println(e)
	}
}

fun formatDuration(duration: Duration) =
	duration.toComponents { h, m, s, _ ->
		"${h}h ${m}m ${s}s"
	}
