package com.cliperoo.app.wellbeing

internal enum class Dialogue {
    INTENTION, GENTLE, STRONG, RESTLESS, FRUSTRATED, EXHAUSTED, MORNING, POSITIVE,
    RECOVERY, CASUAL, REFLECTIVE, EVENING, CLIP
}

internal object ClipperDialogue {
    fun lines(topic: Dialogue): List<String> = when (topic) {
        Dialogue.INTENTION -> listOf(
            "What did we come here for this time?", "Anything in particular we came to see?",
            "A quick check-in, or did something bring us here?", "Before we settle in: what were you looking for?",
            "Are we here for something, or just familiar territory?"
        )
        Dialogue.GENTLE -> listOf(
            "Still here for what you came for?", "A small pause is allowed, even mid-scroll.",
            "We've been here a little while. Still where you want to be?", "Shall we check whether this is still the plan?"
        )
        Dialogue.STRONG -> listOf(
            "This is turning into a longer visit. Want to call it here?", "If you've found what you came for, you can leave the rest.",
            "The feed will still be here later. Your call.", "It's easy to stay on the next thing. It's fine to stop on this one."
        )
        Dialogue.RESTLESS -> listOf(
            "Didn't we have something else to do?", "My corners are starting to fidget.",
            "I think I've seen this corner of the internet before.", "I'm getting a little bent out of shape. A breather might suit us."
        )
        Dialogue.FRUSTRATED -> listOf(
            "Another five minutes, apparently.", "My folds have started forming opinions.",
            "This visit has acquired a sequel.", "The page is getting creased. Want to give it a rest?"
        )
        Dialogue.EXHAUSTED -> listOf(
            "I'm developing folds in places I didn't know existed.", "At this point I'm practically origami.",
            "My corners are asking for a quiet moment.", "I could use a flat surface and a little breathing room."
        )
        Dialogue.MORNING -> listOf(
            "New day, same excellent paperclip.", "Good morning. The page can start wherever you like.",
            "Morning. I've already perfected the art of sitting still."
        )
        Dialogue.POSITIVE -> listOf(
            "It's been quiet in your selected apps for a while.", "A quiet stretch around here. I could get used to this.",
            "Suspiciously peaceful around here.", "That gap between visits gave the page some breathing room."
        )
        Dialogue.RECOVERY -> listOf(
            "My corners are finally straightening out.", "The page is smoothing out a little.",
            "Fewer folds. Same perfectly respectable paperclip.", "Things are settling again, one corner at a time."
        )
        Dialogue.CASUAL -> listOf(
            "Do you think paperclips dream about staplers?", "A paperclip is just a straight line with strong opinions.",
            "I plan to remain exactly this shape today, subject to negotiations.", "I've been told my best angle is all of them.",
            "Sometimes I wonder how the staples are doing. Briefly."
        )
        Dialogue.REFLECTIVE -> listOf(
            "You don't have to be productive every minute, you know.", "A little blank space belongs on every page.",
            "There's room on this page for an unfinished thought.", "A good pause doesn't have to earn its keep."
        )
        Dialogue.EVENING -> listOf(
            "Nothing wrong with calling it a day.", "Evening. The page can wait until tomorrow.",
            "A soft landing seems like a perfectly good plan."
        )
        Dialogue.CLIP -> listOf(
            "Look at us, making actual memories.", "Two Papers, one little moment worth keeping.",
            "A good memory looks right at home in the Archive."
        )
    }

    fun title(topic: Dialogue) = when (topic) {
        Dialogue.INTENTION -> "Back for a look?"
        Dialogue.GENTLE, Dialogue.STRONG -> "A note from Clipper"
        Dialogue.RESTLESS -> "Clipper is getting restless"
        Dialogue.FRUSTRATED -> "A few new creases"
        Dialogue.EXHAUSTED -> "Clipper could use a breather"
        else -> "Clipper"
    }
}
