package com.smolkat.geflipper.core

object DefaultItems {
    /** Known OSRS Grand Exchange tax-exempt item IDs (Old school bond, etc.). */
    val TAX_EXEMPT_IDS: Set<Int> = setOf(
        13190 // Old school bond
    )

    /** 29 curated flipping items ported from the original OSRS Flipper tool snapshot. */
    val SNAPSHOT: List<FlipItem> = listOf(
        FlipItem(2, "Cannonball", ItemCategory.AMMO, 11000, 221, 226, 572337, 571987, 12919641, 20108868),
        FlipItem(536, "Dragon bones", ItemCategory.AMMO, 7500, 3853, 3902, 37607, 37835, 990891, 1076001),
        FlipItem(22124, "Superior dragon bones", ItemCategory.AMMO, 7500, 19371, 19547, 4180, 4474, 204940, 139530),
        FlipItem(21944, "Ruby dragon bolts (e)", ItemCategory.AMMO, 11000, 2668, 2750, 8631, 50104, 569155, 1148555),
        FlipItem(12934, "Zulrah's scales", ItemCategory.AMMO, 30000, 119, 122, 450998, 620813, 15836101, 23740249),

        FlipItem(385, "Shark", ItemCategory.FOOD, 10000, 725, 749, 30439, 56441, 859284, 1546132),
        FlipItem(3144, "Cooked karambwan", ItemCategory.FOOD, 10000, 314, 334, 9758, 12291, 618839, 1022026),
        FlipItem(13441, "Anglerfish", ItemCategory.FOOD, 10000, 1427, 1441, 18820, 64503, 567021, 1399079),
        FlipItem(391, "Manta ray", ItemCategory.FOOD, 10000, 1049, 1092, 2211, 12926, 174979, 304643),

        FlipItem(2434, "Prayer potion(4)", ItemCategory.POTIONS, 2000, 7961, 8033, 8667, 23951, 249393, 831805),
        FlipItem(3024, "Super restore(4)", ItemCategory.POTIONS, 2000, 8540, 8640, 5750, 21017, 195552, 675111),
        FlipItem(6685, "Saradomin brew(4)", ItemCategory.POTIONS, 2000, 5850, 5900, 4089, 23090, 182573, 651170),
        FlipItem(12625, "Stamina potion(4)", ItemCategory.POTIONS, 2000, 3104, 3175, 4116, 8254, 83765, 176327),
        FlipItem(2444, "Ranging potion(4)", ItemCategory.POTIONS, 2000, 2187, 2216, 1697, 12031, 110695, 317027),

        FlipItem(565, "Blood rune", ItemCategory.RUNES, 25000, 306, 306, 808236, 1183072, 26246921, 35402934),
        FlipItem(560, "Death rune", ItemCategory.RUNES, 25000, 203, 209, 705333, 1010255, 23442683, 28841930),
        FlipItem(562, "Chaos rune", ItemCategory.RUNES, 18000, 89, 93, 802433, 1018872, 26066491, 30914222),
        FlipItem(561, "Nature rune", ItemCategory.RUNES, 18000, 166, 167, 302505, 949389, 13592061, 28603295),
        FlipItem(566, "Soul rune", ItemCategory.RUNES, 25000, 288, 295, 733395, 423742, 13419964, 14588179),
        FlipItem(21880, "Wrath rune", ItemCategory.RUNES, 25000, 320, 322, 91916, 312028, 4036213, 5934563),

        FlipItem(207, "Grimy ranarr weed", ItemCategory.HERBS, 11000, 4805, 4860, 16737, 3066, 454041, 157900),
        FlipItem(5295, "Ranarr seed", ItemCategory.HERBS, 200, 22500, 23139, 3738, 2896, 90596, 59857),
        FlipItem(3049, "Grimy toadflax", ItemCategory.HERBS, 13000, 1904, 1965, 10515, 1183, 384395, 122872),
        FlipItem(5296, "Toadflax seed", ItemCategory.HERBS, 600, 645, 654, 610, 403, 40928, 27202),
        FlipItem(3051, "Grimy snapdragon", ItemCategory.HERBS, 11000, 6234, 6275, 9151, 351, 281560, 114502),

        FlipItem(4712, "Ahrim's robetop", ItemCategory.GEAR, 15, 1130000, 1139446, 4, 40, 344, 522),
        FlipItem(4736, "Karil's leathertop", ItemCategory.GEAR, 15, 677342, 707050, 4, 15, 293, 579),
        FlipItem(4720, "Dharok's platebody", ItemCategory.GEAR, 15, 632569, 659698, 8, 1, 117, 121),
        FlipItem(6737, "Berserker ring", ItemCategory.GEAR, 8, 3250475, 3340119, 25, 45, 1067, 1162)
    )
}
