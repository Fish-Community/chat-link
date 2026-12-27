package chatlink

fun <R>ignoreExceptions(fn: () -> R){
	try {
		val _ = fn()
	} catch(e: Exception){
		// println(e)
	}
}
