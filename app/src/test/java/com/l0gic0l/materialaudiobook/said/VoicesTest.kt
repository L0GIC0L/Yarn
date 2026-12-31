package com.l0gic0l.materialaudiobook.said

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.tritomite.client.IAnswer
import com.l0gic0l.tritomite.client.ITritomite
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Yarn with Tritomite, without it, and with a model of its own from older days. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VoicesTest {
    private val app = RuntimeEnvironment.getApplication()
    private val voices = Voices(app, CoroutineScope(Dispatchers.Default), Tritomite(app))
    private val old = File(app.noBackupFilesDir, "speech/small")

    private class Fake : ITritomite.Stub() {
        val parts = mutableSetOf<String>()
        val given = mutableListOf<String>()
        var refuse: String? = null
        var asked: Bundle? = null
        override fun state() = Bundle().apply { putInt(Jobs.VERSION_KEY, 1); putStringArray(Jobs.READY, parts.toTypedArray()) }
        override fun work(job: String, s: Bundle, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer) {
            asked = s
            refuse?.let { answer.failed(it); return }
            if (job == Jobs.GIVE) { given += "${s.getString(Jobs.PART)}/${s.getString(Jobs.FILE)}"; if (given.size == 2) parts += s.getString(Jobs.PART)!!; answer.done(null) }
            else answer.done(Bundle().apply { putStringArray(Jobs.TOKENS, arrayOf(" Call", " me", " Ish", "mael.")); putFloatArray(Jobs.TIMES, floatArrayOf(0.5f, 1f, 1.5f, 1.8f)) })
        }
        override fun stop(answer: IAnswer) = Unit
    }
    private val fake = Fake()

    private fun install() {
        val key = arrayOf(Signature("0a"))
        val pm = shadowOf(app.packageManager)
        pm.getInternalMutablePackageInfo(app.packageName).signatures = key
        @Suppress("DEPRECATION") pm.installPackage(PackageInfo().apply { packageName = Tritomite.PACKAGE; signatures = key })
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(Tritomite.PACKAGE, "x"), fake)
        shadowOf(app).setBindServiceCallsOnServiceConnectedDirectly(true)
    }
    private fun fetched() { old.mkdirs(); for (n in listOf("model.int8.onnx", "tokens.txt", "done")) File(old, n).writeText(n) }
    private fun look() = runBlocking(Dispatchers.Default) { withTimeout(20_000) { voices.look() } }
    private val sound = FloatArray(16_000) { if (it % 2 == 0) 0.5f else -0.5f }

    @Test fun `hears through Tritomite`() {
        install(); fake.parts += Jobs.PART_SPEECH; look()
        assertEquals(setOf(Ear.SMALL), voices.there.value)
        val (words, at) = voices.hear(Ear.SMALL, sound, 16_000, 10_000)
        assertEquals(listOf("Call", "me", "Ishmael."), words); assertEquals(10_420L, at[0])
        assertEquals(Jobs.PART_SPEECH, fake.asked!!.getString(Jobs.PART)); assertEquals(16_000, fake.asked!!.getInt(Jobs.RATE))
        fake.asked = null
        assertTrue(voices.hear(Ear.SMALL, FloatArray(16_000), 16_000, 0).first.isEmpty()); assertEquals("silence is not worth a call", null, fake.asked)
        fake.refuse = "There is no such speech model"
        assertEquals("There is no such speech model", assertThrows(Trouble::class.java) { voices.hear(Ear.SMALL, sound, 16_000, 0) }.message)
    }

    @Test fun `without Tritomite the old model waits`() {
        fetched(); look()
        assertTrue(voices.there.value.isEmpty()); assertFalse(voices.home); assertTrue(File(old, "done").exists())
        assertThrows(Trouble::class.java) { voices.hear(Ear.SMALL, sound, 16_000, 0) }
    }

    @Test fun `the old model moves`() {
        install(); fetched(); fake.refuse = "There is not enough free space on this phone"; look()
        assertTrue(File(old, "model.int8.onnx").exists()); assertTrue(voices.there.value.isEmpty())
        fake.refuse = null; look()
        assertEquals(listOf("speech/model.int8.onnx", "speech/tokens.txt"), fake.given)
        assertEquals(setOf(Ear.SMALL), voices.there.value); assertFalse(old.parentFile!!.exists())
    }
}
