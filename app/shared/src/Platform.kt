package com.khalodark.akfaaapp

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
