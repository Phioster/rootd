package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {
    private fun names(q: String) = commandInput(q)!!.hits.map { it.name }
    private fun spec(name: String) = COMMANDS.first { it.name == name }

    // ---- table ----

    @Test fun tableHas19UniqueNamesInOrder() {
        assertEquals(19, COMMANDS.size)
        assertEquals(COMMANDS.size, COMMANDS.map { it.name }.toSet().size)
        assertEquals(
            listOf("wifi", "wifi restart", "bt", "torch", "lock", "shot", "timer", "alarm", "call", "maps", "yt", "sp", "web", "glenn", "news", "settings", "power", "crash", "crashloop"),
            COMMANDS.map { it.name },
        )
        assertEquals(19, COMMANDS.map { it.id }.toSet().size)
    }

    @Test fun tableHintsAreTheSpecTexts() {
        assertEquals(
            listOf("open switch", "off + on", "bluetooth", "flashlight", "screen off", "screenshot", "minutes", "time", "contact, dial pad", "place", "youtube morphe", "spotify", "web search", "sessions", "news page", "rootd settings", "power menu", "test: crash fallback", "test: crash loop"),
            COMMANDS.map { it.hint },
        )
    }

    // Owner's decision 2026-12-15: `:wifi restart` too runs only when written out.
    @Test fun onlyCrashCommandsAndWifiRestartAreFullOnlyAndGlennHasItsAliases() {
        assertEquals(listOf("wifi restart", "crash", "crashloop"), COMMANDS.filter { it.fullOnly }.map { it.name })
        assertEquals(listOf("g", "claude", "c"), spec("glenn").aliases)
        assertTrue(COMMANDS.filter { it.name != "glenn" }.all { it.aliases.isEmpty() })
    }

    @Test fun noAirplaneCommand() {
        assertTrue(COMMANDS.none { it.name == "airplane" || it.name == "flight" })
        assertTrue(names(":air").isEmpty())
        assertTrue(names(":flight").isEmpty())
    }

    @Test fun titlesShowTheSample() {
        assertEquals(":timer 5", spec("timer").title)
        assertEquals(":wifi restart", spec("wifi restart").title)
        assertEquals(":yt query", spec("yt").title)
        assertEquals(":alarm 7:30", spec("alarm").title)
        assertEquals(":torch", spec("torch").title)
    }

    @Test fun argKindsFollowTheSpec() {
        val withArg = COMMANDS.filter { it.arg != ArgKind.NONE }.map { it.name }
        assertEquals(listOf("timer", "alarm", "call", "maps", "yt", "sp", "web"), withArg)
        assertEquals(ArgKind.MINUTES, spec("timer").arg)
        assertEquals(ArgKind.TIME, spec("alarm").arg)
        assertEquals(ArgKind.CONTACT, spec("call").arg)
    }

    // ---- commandInput ----

    @Test fun notACommandIsNull() {
        assertNull(commandInput("spo"))
        assertNull(commandInput(""))
        assertNull(commandInput("  spo :x"))
    }

    @Test fun colonAloneListsAllInOrder() {
        for (q in listOf(":", ": ", "  :  ")) {
            val i = commandInput(q)!!
            assertNull(i.resolved)
            assertEquals(COMMANDS, i.hits)
        }
    }

    @Test fun filterMatchesNamePrefixOrWordPrefixCaseInsensitive() {
        assertEquals(listOf("wifi", "wifi restart", "web"), names(":W"))
        assertEquals(listOf("wifi restart"), names(":re"))
        assertTrue(names(":xyz").isEmpty())
    }

    @Test fun exactNameResolvesAndComesFirst() {
        val i = commandInput(":wifi")!!
        assertEquals(spec("wifi"), i.resolved)
        assertEquals(listOf("wifi", "wifi restart"), i.hits.map { it.name })
        assertEquals(CommandId.WIFI_RESTART, commandInput(":wifi restart")!!.resolved!!.id)
    }

    @Test fun commandWithoutArgumentResolvesOnlyOnExactName() {
        val i = commandInput(":wifi r")!!
        assertNull(i.resolved)
        assertEquals(listOf("wifi restart"), i.hits.map { it.name })
        assertNull(commandInput(":torch now")!!.resolved)
    }

    @Test fun argumentIsSplitOffAndTidied() {
        val t = commandInput(":timer 5")!!
        assertEquals(spec("timer"), t.resolved)
        assertEquals("5", t.arg)
        assertEquals("lofi beats", commandInput(":yt  lofi beats ")!!.arg)
        assertEquals("lofi beats", commandInput(":yt lofi    beats")!!.arg)
        assertEquals(spec("yt"), commandInput(":YT Lofi")!!.resolved)
        assertEquals("Lofi", commandInput(":YT Lofi")!!.arg)
    }

    @Test fun aliasResolvesAndIsFirstHit() {
        val i = commandInput(":c")!!
        assertEquals(spec("glenn"), i.resolved)
        assertEquals(listOf("glenn", "call", "crash", "crashloop"), i.hits.map { it.name })
    }

    @Test fun longestNameWins() {
        assertEquals(spec("crashloop"), commandInput(":crashloop")!!.resolved)
        assertEquals(spec("crash"), commandInput(":crash")!!.resolved)
        assertEquals(spec("wifi restart"), commandInput(":wifi restart")!!.resolved)
    }

    // ---- hostile arguments ----

    @Test fun argumentIsBoundedAndStripsControlCharacters() {
        val long = "a".repeat(5000)
        val i = commandInput(":web $long")!!
        assertTrue(i.arg.length <= 100)
        assertTrue(i.arg.isNotEmpty())
        val c = commandInput(":web he\u0000llo\u0007 ‮world​\nx\ty")!!
        assertEquals("hello world x y", c.arg)
    }

    @Test fun argumentKeepsPercentQuotesAndEmojiButNeverSplitsAPair() {
        assertEquals("100% \"x\" 'y'", commandInput(":web 100% \"x\" 'y'")!!.arg)
        assertEquals("café 😀", commandInput(":web café 😀")!!.arg)
        val a = commandInput(":web " + "\uD83D\uDE00".repeat(300))!!.arg
        assertEquals("\uD83D\uDE00".repeat(100), a)
    }

    @Test fun loneSurrogateIsDropped() {
        assertEquals("ab", commandInput(":web a\uD83Db")!!.arg)
    }

    @Test fun hugeQueriesAreBoundedNotDropped() {
        assertEquals("x".repeat(100), commandInput(":web " + "x".repeat(100_000))!!.arg)
        assertEquals("hi", commandInput(":web " + " ".repeat(100_000) + "hi")!!.arg)
        assertEquals(CommandStep.Run(CommandId.TORCH, ""), commandEnter(commandInput(":" + "\u200B".repeat(100_000) + "to")!!))
        assertTrue(commandInput(":" + "z".repeat(100_000))!!.hits.isEmpty())
    }

    // ---- commandEnter ----

    private fun enter(q: String) = commandEnter(commandInput(q)!!)

    @Test fun enterRunsTopHitOfAFilter() {
        assertEquals(CommandStep.Run(CommandId.TORCH, ""), enter(":to"))
        assertEquals(CommandStep.Fill(":wifi restart"), enter(":wifi r")) // written out only (owner, 2026-12-15)
        assertEquals(CommandStep.Run(CommandId.CLAUDE, ""), enter(":c"))
        assertEquals(CommandStep.Run(CommandId.WIFI, ""), enter(":wifi"))
    }

    @Test fun enterOnArgumentCommandWithoutArgumentOnlyFills() {
        assertEquals(CommandStep.Fill(":timer "), enter(":timer"))
        assertEquals(CommandStep.Fill(":timer "), enter(":ti"))
        assertEquals(CommandStep.Fill(":yt "), enter(":yt "))
        assertEquals(CommandStep.Fill(":call "), enter(":call"))
    }

    @Test fun enterTimerValidates() {
        assertEquals(CommandStep.Run(CommandId.TIMER, "5"), enter(":timer 5"))
        assertEquals(CommandStep.Run(CommandId.TIMER, "1440"), enter(":timer 1440"))
        for (q in listOf(":timer abc", ":timer 0", ":timer 1441", ":timer 5m", ":timer -1")) {
            assertEquals(q, CommandStep.Say("usage: :timer 1-1440"), enter(q))
        }
    }

    @Test fun enterAlarmValidates() {
        assertEquals(CommandStep.Run(CommandId.ALARM, "7:30"), enter(":alarm 7:30"))
        assertEquals(CommandStep.Say("usage: :alarm 7:30"), enter(":alarm 25:00"))
        assertEquals(CommandStep.Say("usage: :alarm 7:30"), enter(":alarm 7:5"))
    }

    @Test fun enterPassesTextArgumentsOn() {
        assertEquals(CommandStep.Run(CommandId.YT, "lofi beats"), enter(":yt lofi beats"))
        assertEquals(CommandStep.Run(CommandId.CALL, "mama"), enter(":call mama"))
        assertEquals(CommandStep.Run(CommandId.WEB, "x"), enter(":web x"))
    }

    @Test fun crashCommandsNeverRunFromAnAbbreviation() {
        assertEquals(CommandStep.Fill(":crash"), enter(":cr"))
        assertEquals(CommandStep.Run(CommandId.CRASH, ""), enter(":crash"))
        assertEquals(CommandStep.Fill(":crashloop"), enter(":crashl"))
        assertEquals(CommandStep.Run(CommandId.CRASHLOOP, ""), enter(":crashloop"))
        assertEquals(CommandStep.Run(CommandId.CRASH, ""), enter(":CRASH"))
    }

    @Test fun unknownOrEmptyClears() {
        assertEquals(CommandStep.Clear, enter(":xyz"))
        assertEquals(CommandStep.Clear, enter(":"))
        assertEquals(CommandStep.Clear, enter(": "))
    }

    // ---- commandTap ----

    @Test fun tapRunsOrFills() {
        assertEquals(CommandStep.Run(CommandId.TORCH, ""), commandTap(spec("torch")))
        assertEquals(CommandStep.Fill(":wifi restart"), commandTap(spec("wifi restart"))) // written out only
        assertEquals(CommandStep.Fill(":timer "), commandTap(spec("timer")))
        assertEquals(CommandStep.Fill(":yt "), commandTap(spec("yt")))
        assertEquals(CommandStep.Fill(":crash"), commandTap(spec("crash")))
        assertEquals(CommandStep.Fill(":crashloop"), commandTap(spec("crashloop")))
    }

    @Test fun hintDependsOnMorphe() {
        assertEquals("youtube morphe", commandHint(spec("yt"), true))
        assertEquals("youtube", commandHint(spec("yt"), false))
        assertEquals("spotify", commandHint(spec("sp"), false))
    }

    // ---- parsers ----

    @Test fun timerMinutes() {
        assertEquals(5, parseTimerMinutes("5"))
        assertEquals(90, parseTimerMinutes(" 90 "))
        assertEquals(1, parseTimerMinutes("1"))
        assertEquals(1440, parseTimerMinutes("1440"))
        assertEquals(5, parseTimerMinutes("05"))
        for (s in listOf("0", "-3", "1441", "5m", "", "1 2", "٥", "9".repeat(40))) assertNull(s, parseTimerMinutes(s))
    }

    @Test fun alarmTime() {
        assertEquals(7 to 30, parseAlarmTime("7:30"))
        assertEquals(7 to 30, parseAlarmTime("07:30"))
        assertEquals(7 to 30, parseAlarmTime("07.30"))
        assertEquals(7 to 30, parseAlarmTime("7.30"))
        assertEquals(7 to 30, parseAlarmTime("730"))
        assertEquals(7 to 30, parseAlarmTime("0730"))
        assertEquals(7 to 0, parseAlarmTime("7"))
        assertEquals(23 to 59, parseAlarmTime("23:59"))
        assertEquals(0 to 5, parseAlarmTime("0:05"))
        assertEquals(0 to 0, parseAlarmTime("0"))
        assertEquals(13 to 0, parseAlarmTime(" 13 "))
        for (s in listOf("24:00", "7:60", "7:3x", "12345", "", "7:5", "24", "2460", "-7", "7:", ":30", "7:30:10")) assertNull(s, parseAlarmTime(s))
    }

    @Test fun alarmLineIsPadded() {
        assertEquals("alarm: 07:05", alarmLine(7, 5))
        assertEquals("alarm: 23:59", alarmLine(23, 59))
        assertEquals("alarm: 00:00", alarmLine(0, 0))
    }

    @Test fun dialableKeepsOnlyDialCharacters() {
        assertEquals("023112345", dialable("0231 123-45"))
        assertEquals("+4923112345", dialable("+49 (231) 12345"))
        assertEquals("+4923112345", dialable("+49 231 / 123-45"))
        assertEquals("*100#", dialable("*100#"))
        assertEquals("112", dialable("112"))
        // Task 9 ruling (follows the owner's "a typed number only opens the dial pad"): one digit is enough, so "12"
        // moved from the refused list to the accepted one below.
        for (s in listOf("mama", "1+2", "", "0231x123", "1".repeat(60), "+", "++123")) assertNull(s, dialable(s))
    }

    @Test fun dialableNeedsOnlyOneDigit() {
        for ((s, d) in listOf("1" to "1", "12" to "12", "*#06#" to "*#06#", "#31#" to "#31#", "+1" to "+1", " 1 " to "1", "(1)" to "1"))
            assertEquals(s, d, dialable(s))
        for (s in listOf("+", "-", "*", "#", "*#", " - ", "()", ".", "/", "1".repeat(31), "1 a")) assertNull(s, dialable(s))
        assertEquals("1".repeat(30), dialable("1".repeat(30)))
    }

    // ---- SysAck ----

    @Test fun sysAck() {
        assertEquals(SysAck(true, null), decodeSysAck("{\"ok\":true}"))
        assertEquals(SysAck(false, "api missing"), decodeSysAck("{\"ok\":false,\"error\":\"api missing\"}"))
        for (s in listOf(null, "", "  ", "garbage", "[]", "{\"ok\":\"yes\"}", "{}")) assertEquals(s, SysAck(false, null), decodeSysAck(s))
        assertEquals(SysAck(false, null), decodeSysAck("{\"ok\":false,\"error\":5}"))
        assertTrue(decodeSysAck("{\"ok\":false,\"error\":\"" + "x".repeat(5000) + "\"}").error!!.length <= 120)
    }

    // ---- wifi restart lines ----

    private fun out(stdout: String? = null, exit: Int? = 0, msg: String? = null, timedOut: Boolean = false) =
        TermuxOutcome(exitCode = exit, err = null, errmsg = msg, stdout = stdout, timedOut = timedOut)
    private val ok = "{\"ok\":true}"
    private val bad = "{\"ok\":false,\"error\":\"x\"}"

    @Test fun wifiLinesForMissingParts() {
        assertEquals("termux is not installed", wifiRestartLine(false, true, true, null, null))
        assertEquals("termux permission missing", wifiRestartLine(true, false, true, null, null))
        assertEquals("termux:api app missing", wifiRestartLine(true, true, false, out(ok), true))
    }

    @Test fun wifiLinesForTermuxProblems() {
        assertEquals("open termux once", wifiRestartLine(true, true, true, out(msg = "app is in background", exit = null), null))
        assertEquals("termux: open termux, run termux-reload-settings", wifiRestartLine(true, true, true, out(msg = "allow-external-apps", exit = null), null))
        assertEquals("run termux/install.sh in termux", wifiRestartLine(true, true, true, out(stdout = "", exit = 127), null))
        assertEquals("termux did not answer", wifiRestartLine(true, true, true, out(exit = null, timedOut = true), null))
        assertEquals("termux did not answer", wifiRestartLine(true, true, true, null, null))
    }

    @Test fun wifiLinesTellTheTruthAfterTheAck() {
        assertEquals("wifi back on", wifiRestartLine(true, true, true, out(ok), true))
        assertEquals("wifi is still off: use :wifi", wifiRestartLine(true, true, true, out(ok), false))
        assertEquals("wifi is still off: use :wifi", wifiRestartLine(true, true, true, out(bad, exit = 1), false))
        assertEquals("wifi restart failed", wifiRestartLine(true, true, true, out(bad, exit = 1), true))
        assertEquals("wifi restart sent", wifiRestartLine(true, true, true, out(ok), null))
        assertEquals("wifi restart failed", wifiRestartLine(true, true, true, out("junk", exit = 1), null))
    }

    @Test fun noAnswerDependsOnWhatAndroidSays() {
        val t = out(exit = null, timedOut = true)
        assertEquals("wifi is still off: use :wifi", wifiRestartLine(true, true, true, t, false))
        assertEquals("wifi is on", wifiRestartLine(true, true, true, t, true))
        assertEquals("termux did not answer", wifiRestartLine(true, true, true, t, null))
    }

    @Test fun missingSysScriptIsReadFromTheErrorMessage() {
        val gone = "/data/data/com.termux/files/home/.local/bin/rootd-sys: No such file or directory"
        val line = "run termux/install.sh in termux"
        assertEquals(line, wifiRestartLine(true, true, true, out(exit = null, msg = gone), null))
        assertEquals(line, wifiRestartLine(true, true, true, out(exit = null, msg = gone, timedOut = true), null))
        assertEquals(line, wifiRestartLine(true, true, true, out(exit = null, msg = "bash: rootd-sys: command not found"), true))
        assertEquals(line, wifiRestartLine(true, true, true, out(exit = null, msg = "/x/rootd-sys: not found"), false))
        // another file that is missing is not the script
        assertEquals("wifi restart failed", wifiRestartLine(true, true, true, out(exit = null, msg = "/x/other: No such file or directory"), null))
    }

    @Test fun missingTermuxApiToolInsideTermux() {
        val apiMissing = "{\"ok\":false,\"error\":\"api missing\"}"
        assertEquals("run pkg install termux-api in termux", wifiRestartLine(true, true, true, out(apiMissing, exit = 1), null))
        assertEquals("run pkg install termux-api in termux", wifiRestartLine(true, true, true, out(apiMissing, exit = 1), false))
        assertEquals("run pkg install termux-api in termux", wifiRestartLine(true, true, true, out(apiMissing, exit = 1), true))
    }

    @Test fun missingJqInsideTermuxReusesTheClaudeLine() {
        val jq = "{\"ok\":false,\"error\":\"jq missing\"}"
        assertEquals(ClaudeProblem.TOOL_MISSING.line, wifiRestartLine(true, true, true, out(jq, exit = 1), null))
    }

    // ---- bare colon and prefixes ----

    @Test fun colonWithOnlyInvisibleCharactersIsBare() {
        for (q in listOf(":\u200B", ":\u202E", ":\u0007", ": \u200B\u0007 ")) {
            assertEquals(q, CommandStep.Clear, enter(q))
        }
    }

    @Test fun singleLetterPrefixesPinTheTableOrder() {
        assertEquals(CommandStep.Run(CommandId.SHOT, ""), enter(":s"))      // shot, sp, settings
        assertEquals(CommandStep.Run(CommandId.TORCH, ""), enter(":t"))     // torch, timer
        assertEquals(CommandStep.Fill(":wifi restart"), enter(":r")) // word "restart"; written out only
        assertEquals(CommandStep.Run(CommandId.POWER, ""), enter(":p"))
        assertEquals(CommandStep.Run(CommandId.WIFI, ""), enter(":w"))      // wifi, wifi restart, web
        assertEquals(CommandStep.Run(CommandId.CLAUDE, ""), enter(":c"))
        assertEquals(listOf("shot", "sp", "settings"), names(":s"))
        assertEquals(listOf("torch", "timer"), names(":t"))
    }

    // ---- owner's decision 2026-12-15: :wifi restart only written out ----

    @Test fun wifiRestartRunsOnlyWrittenOut() {
        assertEquals(CommandStep.Run(CommandId.WIFI_RESTART, ""), enter(":wifi restart"))
        assertEquals(CommandStep.Run(CommandId.WIFI_RESTART, ""), enter(":WIFI  RESTART"))
        assertEquals(CommandStep.Run(CommandId.WIFI_RESTART, ""), enter("  :wifi restart "))
        for (q in listOf(":r", ":re", ":restart", ":wifi r", ":wifi res", ":wifi restar")) assertEquals(q, CommandStep.Fill(":wifi restart"), enter(q))
        // The Wi-Fi panel stays one letter away.
        assertEquals(CommandStep.Run(CommandId.WIFI, ""), enter(":w"))
        assertEquals(CommandStep.Run(CommandId.WIFI, ""), enter(":wifi"))
        assertEquals(CommandStep.Run(CommandId.WIFI, ""), enter(":wi"))
    }
}
