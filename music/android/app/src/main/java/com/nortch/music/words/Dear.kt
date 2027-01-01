package com.nortch.music.words

// What's said to whoever somebody made something special for. {name}: them; {from}: who made it.

/** What who made it is called in their app, unless the two picked another name. Nobody else sees it. */
const val PET = "Duckkie"

/** What their face says: by how it looks, or by what just happened. */
val DEAR_SAYS: Map<String, List<String>> = mapOf(
    "laugh" to listOf("Hehehe that ticklesss", "Stoppp hahaha", "Again! Againnn!", "You're so sillyyy"),
    "wink" to listOf("I saw thattt ;)", "Psst… cutieee", "Our little secrettt"),
    "love" to listOf("You and onlyyy you ♡", "Youuu make me melttt", "My heart did a flippp", "Always youuu ♡"),
    "kiss" to listOf("Mwahhh ♡", "One more? Mwahhh", "That's for your cheekkk ♡"),
    "shy" to listOf("Stoppp I'm blushinggg", "Eee don't look at meee", "Too cuteee, I can't"),
    "oh" to listOf("Ohhh it's youuu!", "Boop! You got meee", "Waittt, do that againnn"),
    "cat" to listOf("Meowww", "Pet me moreee", "Purrr… purrr…"),
    "peek" to listOf("Peek-a-booo!", "Can't see meee", "Guess whooo"),
    "stroke" to listOf("Mmm… more of thattt", "So softtt ♡", "I could stay like thisss", "Don't stoppp"),
    "hold" to listOf("Come hereee…", "Closer… closerrr…", "Hug is loadinggg…"),
    "hug" to listOf("Huggg! Never letting gooo", "Best hug everrr ♡", "Warmmm… just like youuu"),
    "sent" to listOf("{from} got that hug, tooo ♡", "That hug flew to {from} ♡"),
    "liked" to listOf("Ooooh you love this oneee", "Kept in your hearttt ♡", "Good tasteee, {name}"),
    "song" to listOf("Ooooh this songgg", "La la laaa", "Sing it with meee", "Turn it uppp", "This one feels like youuu"),
    "sad" to listOf("No internettt… but I'm hereee", "Come back, Wi-Fiii"),
    "sleepy" to listOf("Sleep soonnn, okay?", "One more song, then sleeep", "Goodnighttt, {name} ♡", "Yawnnn… stay a littleee"),
    "idle" to listOf("Still hereee ♡", "Hmm hmm hmmm…", "I like it when you're hereee", "Drink some waterrr, okay?", "You look niceee today", "Thinking about youuu", "Psst… tap meee", "Hold me for a huggg"),
    "wear" to listOf("How do I lookkk?", "Fancyyy!", "Do you like ittt?", "Prettyyy, like youuu"),
    "jar" to listOf("That one's for youuu", "Read it twiceee ♡", "I mean every worddd"),
    "with" to listOf("{from} is listening, tooo ♡"),
)
fun dearly(what: String, n: Int, name: String, from: String) = DEAR_SAYS[what].orEmpty().let { l -> if (l.isEmpty()) "" else l[Math.floorMod(n, l.size)].replace("{name}", name).replace("{from}", from.ifEmpty { "Your person" }) }

/** What's in the jar at first: one opens a day. Whoever makes it changes the words. */
val JAR = listOf(
    "Youuu and only youuu. That's the whole note ♡",
    "Your laugh is my favourite sounddd. Sorry, every song ever.",
    "If today is hard: breathe, play one song, and know I'm on your sideee.",
    "I saved you the best seat in my hearttt.",
    "Did you drink water todayyy? Go. I'll waittt.",
    "You make normal days feel like Sundayyy.",
    "One smile, please. Yesss, that one ♡",
    "I'm proud of youuu. For the big things, and the small onesss.",
    "Out of every person in the whole worlddd: youuu.",
    "Play something loud and dance like nobody's homeee.",
    "Whatever worries you, you've made it through worseee. You got thisss.",
    "You are somebody's favourite person. (Mineee.)",
    "Today's mission: do one thing that's only for youuu.",
    "If hugs were songs, you'd have the longest playlisttt.",
    "Look in the mirror and say hiii to my favourite faceee.",
    "Thank you for being exactly youuu.",
    "I hope something tiny makes you happy todayyy.",
    "You don't have to be perfect. You're already my favouriteee.",
    "Close your eyes for ten secondsss. That was me, holding your hand ♡",
    "Even on a bad hair day: cutieee.",
    "Some people are sunshine. You're the whole summerrr.",
    "Eat something yummy todayyy, and tell me what it wasss.",
    "If you're reading this, you're cuteee. Those are the rulesss.",
    "Whatever today does: at the end of it there's musiccc, and meee.",
    "You and onlyyy you. Today, tooo.",
    "I like how you say my nameee.",
    "Your messages are the best part of my phoneee.",
    "Promise me to rest a little todayyy.",
    "I'd pick you again. Every timeee.",
    "You're allowed to have a slow dayyy.",
    "Fun fact: I thought of you before you opened thisss.",
    "Keep this one for a rainy day: you are so, so loveddd.",
    "Whatever happens, I'm your number one fannn.",
    "Be kind to yourself todayyy. That's my favourite person you're talking tooo.",
    "If I could keep your laugh, this jar would be fullll.",
    "Somewhere in here is our songgg. Find it and play it twice.",
    "I still think about the first time you made me laughhh.",
    "You plus music plus a window seat: perfecttt.",
    "Send me one photo of your skyyy today.",
    "There's another note tomorrow. So you have to come backkk ♡",
)

/** A note somebody took out of the jar, and the day ("2027-01-01"). */
data class Taken(val day: String, val text: String)
/** The next one in the jar, or null when today's is out already. */
fun nextNote(jar: List<String>, taken: List<Taken>, today: String): String? = if (jar.isEmpty() || taken.lastOrNull()?.day == today) null else jar.firstOrNull { j -> taken.none { it.text == j } } ?: jar[taken.size % jar.size]
/** How many are still folded. (When all were out, they all go back in.) */
fun notesLeft(jar: List<String>, taken: List<Taken>): Int = jar.count { j -> taken.none { it.text == j } }.let { if (it == 0) jar.size else it }
