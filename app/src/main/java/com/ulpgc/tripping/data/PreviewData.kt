package com.ulpgc.tripping.data

import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import java.util.Calendar
import java.util.TimeZone

/**
 * Fixture data for the @Preview composables and the unit tests.
 *
 * It never reaches the app runtime: the app loads real users and trips from
 * Firestore through AppDataRepository, while this object only feeds the
 * previews and the fakes of the tests.
 */
object PreviewData {

    private fun photo(seed: String, description: String = "") =
        TripPhoto(
            id = seed,
            url = "https://picsum.photos/seed/$seed/600/400",
            description = description
        )

    /**
     * Wall-clock moment of a trip from an hour and a minute, built in
     * UTC like every stored instant: `timeLabel` renders in UTC, so the
     * sample trips show exactly these hours on any device (point 38).
     */
    private fun at(hour: Int, minute: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }.timeInMillis

    /** Latitude and longitude of every sample place, for the map pins. */
    private val coordinates: Map<String, Pair<Double, Double>> = mapOf(
        "Las Palmas GC" to (28.1235 to -15.4363),
        "Tejeda" to (27.9951 to -15.6146),
        "Maspalomas" to (27.7606 to -15.5860),
        "Santa Cruz" to (28.4636 to -16.2518),
        "La Laguna" to (28.4853 to -16.3201),
        "Athens" to (37.9838 to 23.7275),
        "Mykonos" to (37.4467 to 25.3289),
        "Paris" to (48.8566 to 2.3522),
        "Versailles" to (48.8049 to 2.1204),
        "Rome" to (41.9028 to 12.4964),
        "Vatican City" to (41.9029 to 12.4534),
        "Tokyo" to (35.6762 to 139.6503),
        "Hakone" to (35.2324 to 139.1069),
        "Kyoto" to (35.0116 to 135.7681),
        "Nara" to (34.6851 to 135.8048),
        "Berlin" to (52.5200 to 13.4050),
        "Potsdam" to (52.3906 to 13.0645),
        "Amsterdam" to (52.3676 to 4.9041),
        "Utrecht" to (52.0907 to 5.1214),
        "Oia" to (36.4618 to 25.3753),
        "Fira" to (36.4167 to 25.4318)
    )

    /** Description of some sample places (the default text of a stop). */
    private val descriptions: Map<String, String> = mapOf(
        "Las Palmas GC" to "Arrived in the morning and spent the day between Vegueta and Las Canteras beach.",
        "Tejeda" to "Mountain day in the centre of the island, with the clouds below us.",
        "Maspalomas" to "Walked across the dunes to the lighthouse at sunset.",
        "Santa Cruz" to "City walk, the market and an early night before the Teide.",
        "Athens" to "Old town, the Plaka and far too much souvlaki.",
        "Paris" to "Museums in the morning, the river in the evening."
    )

    /**
     * One stop of a trip with its own date and the photos taken there.
     * [captions] maps the id of a photo to its optional caption. The
     * description of the place comes from [descriptions] and the
     * coordinates of the pin from [coordinates].
     */
    private fun place(
        name: String,
        date: String,
        vararg seeds: String,
        captions: Map<String, String> = emptyMap()
    ) = TripPlace(
        name = name,
        date = date,
        description = descriptions[name].orEmpty(),
        photos = seeds.map { seed -> photo(seed, captions[seed].orEmpty()) },
        latitude = coordinates[name]?.first,
        longitude = coordinates[name]?.second
    )

    val users: List<User> = listOf(
        User(
            id = "u_daniela",
            username = "daniela",
            email = "daniela.melian102@alu.ulpgc.es",
            realName = "Daniela Melián",
            followerIds = listOf("u_nicolas", "u_lucia", "u_mark"),
            followingIds = listOf("u_nicolas", "u_sofia"),
            // Follow requests only exist on private profiles. Daniela is
            // private with two pending requests so the whole flow can be
            // demonstrated: banner, accept/decline, and switching the
            // profile to public accepts them automatically.
            isPrivate = true,
            pendingFollowerRequestIds = listOf("u_pablo", "u_eva")
        ),
        User(
            id = "u_nicolas",
            username = "nicolas",
            email = "nbergholz@alu.ulpgc.es",
            realName = "Niklas Bergholz",
            followerIds = listOf("u_daniela", "u_sofia"),
            followingIds = listOf("u_daniela", "u_mark", "u_lucia")
        ),
        User(
            id = "u_lucia",
            username = "lucia.travels",
            email = "lucia@example.com",
            followerIds = listOf("u_nicolas"),
            followingIds = listOf("u_daniela", "u_nicolas")
        ),
        User(
            id = "u_mark",
            username = "markwanderer",
            email = "mark@example.com",
            followerIds = listOf("u_nicolas"),
            followingIds = listOf("u_nicolas"),
            // Private demo profile: following him requires an accepted request.
            isPrivate = true
        ),
        User(
            id = "u_sofia",
            username = "sofiaonthego",
            email = "sofia@example.com",
            followerIds = listOf("u_daniela"),
            followingIds = listOf("u_daniela", "u_nicolas")
        ),
        User(
            id = "u_pablo",
            username = "pablo_trip",
            email = "pablo@example.com"
        ),
        User(
            id = "u_eva",
            username = "eva.wild",
            email = "eva@example.com"
        )
    )

    val trips: List<Trip> = listOf(
        Trip(
            id = "t_gran_canaria",
            name = "Gran Canaria",
            pinColorHex = "#DB6637",
            places = listOf(
                place(
                    "Las Palmas GC", "12/03/2026", "gc1", "gc2", "gc3",
                    captions = mapOf("gc1" to "Sunset walk at the Bufa.")
                ),
                // The trip spans three days: every stop has its own date.
                place("Tejeda", "13/03/2026", "td1", "td2", captions = mapOf("td1" to "Roque Nublo hike.")),
                place("Maspalomas", "14/03/2026", "mp1")
            ),
            authorId = "u_daniela",
            createdAt = at(14, 0),
            // nicolas liked the first trip of daniela.
            likedBy = listOf("u_nicolas")
        ),
        Trip(
            id = "t_tenerife",
            name = "Tenerife",
            pinColorHex = "#2C7F86",
            places = listOf(
                place("Santa Cruz", "02/02/2026", "tf1", "tf2", captions = mapOf("tf1" to "Hike up to Mount Teide.")),
                place("La Laguna", "03/02/2026", "tl1")
            ),
            authorId = "u_daniela",
            createdAt = at(9, 30)
        ),
        Trip(
            id = "t_greece",
            name = "Greece",
            pinColorHex = "#688DAA",
            places = listOf(
                place("Athens", "20/01/2026", "gr1", "gr2", "gr3", captions = mapOf("gr1" to "The Acropolis at sunrise.")),
                place("Mykonos", "21/01/2026", "my1")
            ),
            authorId = "u_nicolas",
            createdAt = at(14, 0),
            likedBy = listOf("u_daniela", "u_lucia", "u_sofia")
        ),
        Trip(
            id = "t_paris",
            name = "Paris",
            pinColorHex = "#B0545B",
            places = listOf(
                place("Paris", "11/12/2025", "pa1", "pa2", captions = mapOf("pa1" to "Croissants and the Seine.")),
                place("Versailles", "12/12/2025", "ve1")
            ),
            authorId = "u_lucia",
            createdAt = at(18, 45),
            likedBy = listOf("u_nicolas", "u_daniela")
        ),
        Trip(
            id = "t_rome",
            name = "Rome",
            pinColorHex = "#4E8A5B",
            places = listOf(
                place("Rome", "03/11/2025", "ro1", "ro2", "ro3", captions = mapOf("ro1" to "Lost in the old town.")),
                place("Vatican City", "04/11/2025", "va1")
            ),
            authorId = "u_mark",
            createdAt = at(12, 15),
        ),
        Trip(
            id = "t_tokyo",
            name = "Tokyo",
            pinColorHex = "#7B5EA7",
            places = listOf(
                place("Tokyo", "18/10/2025", "to1", "to2", captions = mapOf("to1" to "Neon nights in Shibuya.")),
                place("Hakone", "19/10/2025", "ha1")
            ),
            authorId = "u_sofia",
            createdAt = at(21, 5),
            likedBy = listOf("u_daniela", "u_nicolas")
        ),
        Trip(
            id = "t_kyoto",
            name = "Kyoto",
            pinColorHex = "#5B6FB5",
            places = listOf(
                place("Kyoto", "18/12/2025", "ky1", "ky2", captions = mapOf("ky1" to "Bamboo forests and quiet temples.")),
                place("Nara", "19/12/2025", "na1")
            ),
            authorId = "u_pablo",
            createdAt = at(18, 20)
        ),
        Trip(
            id = "t_berlin",
            name = "Berlin",
            pinColorHex = "#243A4F",
            places = listOf(
                place("Berlin", "05/10/2025", "be1", "be2", captions = mapOf("be1" to "Cold autumn walk by the Spree.")),
                place("Potsdam", "06/10/2025", "po1")
            ),
            authorId = "u_nicolas",
            createdAt = at(11, 0)
        ),
        Trip(
            id = "t_amsterdam",
            name = "Amsterdam",
            pinColorHex = "#DB6637",
            places = listOf(
                place("Amsterdam", "20/01/2026", "am1", "am2", captions = mapOf("am1" to "Canals at golden hour.")),
                place("Utrecht", "21/01/2026", "ut1")
            ),
            authorId = "u_lucia",
            createdAt = at(16, 40)
        ),
        Trip(
            id = "t_santorini",
            name = "Santorini",
            pinColorHex = "#688DAA",
            places = listOf(
                place("Oia", "25/09/2025", "sa1", "sa2", captions = mapOf("sa1" to "White houses and blue domes.")),
                place("Fira", "26/09/2025", "fi1")
            ),
            authorId = "u_sofia",
            createdAt = at(7, 15)
        )
    )

    fun usersByIds(ids: List<String>): List<User> =
        ids.mapNotNull { id -> users.find { it.id == id } }
}
