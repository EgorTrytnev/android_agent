package com.example.egoridze

import android.app.Application
import android.content.Context
import com.example.egoridze.agent.AgentAppContainer

class EgoridzeApplication : Application() {
    lateinit var container: AgentAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AgentAppContainer(this)
    }
}

fun Context.agentAppContainer(): AgentAppContainer {
    return (applicationContext as EgoridzeApplication).container
}
