package org.worldend.app;

/** The list of tools, grouped for the Tools screen. */
final class Tools {
    private Tools() {}

    static final String[][] ALL = {
        // id, name, group, what it does
        {"torch", "Torch", "Light and signals", "Works with the screen off"},
        {"sos", "SOS signal", "Light and signals", "Flash and whistle, repeating"},
        {"morse", "Morse message", "Light and signals", "Send any words by light or sound"},
        {"sign", "Big sign", "Light and signals", "Large words to hold up"},
        {"map", "Map", "Finding the way", "Cranleigh and 25 km around, no internet needed"},
        {"find", "Find a place", "Finding the way", "Nearest water, hospital or pharmacy, and any street"},
        {"compass", "Compass", "Finding the way", "Points to true north or a saved place"},
        {"position", "Position and places", "Finding the way", "GPS works with no signal or internet"},
        {"sun", "Sun and moon", "Finding the way", "Sunrise, sunset, moon, direction"},
        {"cpr", "CPR beat", "First aid", "Keeps time and counts for you"},
        {"timelog", "Time log", "First aid", "When was the tourniquet or dose?"},
        {"bleach", "Bleach for water", "Water and food", "How many drops to add"},
        {"rations", "Days left", "Water and food", "How long your supplies last"},
        {"supplies", "Supplies", "Water and food", "What you have and use-by dates"},
        {"battery", "Battery plan", "Phone and weather", "Make the charge last for days"},
        {"storm", "Storm distance", "Phone and weather", "Lightning, thunder, air pressure"},
        {"share", "Give this app to someone", "Phone and weather", "Phone to phone, no internet"},
        // Reached from other screens
        {"people", "People and code word", "", ""},
        {"medical", "Medical card", "", ""},
        {"notes", "Notes", "", ""},
        {"check-kit", "Get ready", "", ""},
        {"backup", "Back up and restore", "", ""},
    };

    static final String[] IDS = new String[ALL.length];
    static { for (int i = 0; i < ALL.length; i++) IDS[i] = ALL[i][0]; }

    static String name(String id) {
        for (String[] t : ALL) if (t[0].equals(id)) return t[1];
        return id;
    }
}
