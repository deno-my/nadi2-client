package com.nadi2.client.ui

import androidx.lifecycle.Lifecycle.Event
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlin.test.Test
import kotlin.test.assertEquals

class AppInFrontTest {
    private val front = AppInFront()
    private var recreated = false

    private inner class Activity : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { addObserver(front.observer { recreated }) }

        /** What [events] make of it, one after another. */
        fun goes(vararg events: Event) = events.map {
            lifecycle.handleLifecycleEvent(it)
            front.notifications.appActive.value
        }
    }

    @Test
    fun itIsInFrontFromStartToStop() {
        assertEquals(false, front.notifications.appActive.value)
        val activity = Activity()
        assertEquals(listOf(false, true, true), activity.goes(Event.ON_CREATE, Event.ON_START, Event.ON_RESUME))
        assertEquals(listOf(true, false), activity.goes(Event.ON_PAUSE, Event.ON_STOP), "another app, the home screen or the screen off")
        assertEquals(listOf(true, true), activity.goes(Event.ON_START, Event.ON_RESUME))
    }

    @Test
    fun aSheetOverTheAppIsNotLeaving() {
        val activity = Activity()
        activity.goes(Event.ON_CREATE, Event.ON_START, Event.ON_RESUME)
        assertEquals(listOf(true, true), activity.goes(Event.ON_PAUSE, Event.ON_RESUME))
    }

    @Test
    fun turningThePhoneIsNotLeavingButClosingTheAppIs() {
        val first = Activity()
        first.goes(Event.ON_CREATE, Event.ON_START, Event.ON_RESUME)
        recreated = true
        assertEquals(listOf(true, true, true), first.goes(Event.ON_PAUSE, Event.ON_STOP, Event.ON_DESTROY))
        recreated = false
        val second = Activity()
        assertEquals(listOf(true, true, true), second.goes(Event.ON_CREATE, Event.ON_START, Event.ON_RESUME))
        assertEquals(listOf(true, false, false), second.goes(Event.ON_PAUSE, Event.ON_STOP, Event.ON_DESTROY))
    }
}
