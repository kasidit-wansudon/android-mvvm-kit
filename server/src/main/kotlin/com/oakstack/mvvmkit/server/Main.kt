package com.oakstack.mvvmkit.server

fun main(args: Array<String>) {
    val port = args.firstOrNull()?.toInt() ?: 10240
    val server = DevServer(port, log = ::println)
    server.beforeSending = { Thread.sleep(300) }
    server.addAccount("Mali Srisuk", "mali@example.com", "demo-password")
    server.addAccount("Somchai Jaidee", "somchai@example.com", "demo-password", role = "admin")
    println("Listening on ${server.url}, for the Android emulator http://10.0.2.2:$port/")
    println("Sign in with mali@example.com and demo-password. Access tokens live for one minute. Stop with Ctrl+C.")
    Thread.currentThread().join()
}
