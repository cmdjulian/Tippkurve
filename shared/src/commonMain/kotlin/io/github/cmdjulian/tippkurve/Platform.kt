package io.github.cmdjulian.tippkurve

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
