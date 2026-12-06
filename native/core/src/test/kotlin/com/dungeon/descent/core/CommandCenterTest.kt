package com.dungeon.descent.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports CommandCenterTests. */
class CommandCenterTest {
    private val acct = CommandCenter.Account(gold = 120, characters = 2, fragments = 3, coins = 4)

    @Test fun commands() {
        val cc = CommandCenter()
        assertEquals("You have 120 gold.", cc.run("gold", acct, false).spoken)
        val go = cc.run("go hall of records", acct, false)
        assertEquals(CommandCenter.Action.Go("hall of records"), go.action)
        assertEquals("Opening Hall Of Records...", go.lines.last().text)
        assertNull(cc.run("go nowhere", acct, false).action)
        assertNull(cc.run("redeem ddbd26", acct, false).action, "no codes")
        assertNull(cc.run("cancel schedule", acct, false).action)
        assertEquals(CommandCenter.Kind.err, cc.run("blah", acct, false).lines.last().kind)
        assertEquals(CommandCenter.help.size + 1, cc.run("help", acct, false).lines.size)
    }

    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun parseTime() {
        val now = utc(2026, 1, 1, 22)
        assertEquals(utc(2026, 1, 2, 0), CommandCenter.parseTime("12am", now, ZoneOffset.UTC))
        assertEquals(utc(2026, 1, 1, 23, 30), CommandCenter.parseTime("11:30pm", now, ZoneOffset.UTC))
        assertEquals(utc(2026, 1, 2, 7, 5), CommandCenter.parseTime("7:05", now, ZoneOffset.UTC))
        assertNull(CommandCenter.parseTime("noonish", now, ZoneOffset.UTC))
        assertNull(CommandCenter.parseTime("25:00", now, ZoneOffset.UTC))
        val r = CommandCenter().run("start afk at 11:30pm", acct, false, now, ZoneOffset.UTC)
        assertEquals(CommandCenter.Action.ScheduleAFK(utc(2026, 1, 1, 23, 30)), r.action)
        assertTrue(r.spoken.contains("1 hours and 30 minutes"))
    }

    @Test fun terminalCreator() {
        val cc = CommandCenter()
        cc.run("create character", acct, false)
        assertTrue(cc.creating)
        assertEquals(CommandCenter.Kind.err, cc.run("zzz", acct, false).lines.last().kind)
        for (s in listOf("1", "elf", "3", "frost", "1", "Aria")) cc.run(s, acct, false)
        val a = cc.run("no", acct, false).action as CommandCenter.Action.Create
        assertFalse(a.afk)
        assertEquals("Aria", a.character.name)
        assertEquals(GameData.classes[0].id, a.character.cls)
        assertEquals("Elf", a.character.race)
        assertEquals("Frosthold Abyss", a.character.dungeon)
        assertFalse(cc.creating)
    }
}
