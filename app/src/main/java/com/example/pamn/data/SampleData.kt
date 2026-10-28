package com.example.pamn.data

import com.example.pamn.data.model.AppUiState
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.TripPhoto
import com.example.pamn.data.model.TripPlace
import com.example.pamn.data.model.User

/**
 * Sample data used to lay out the Explore and Profile screens.
 *
 * This is provisional data for the UI; it will be replaced by Room (local)
 * and Firebase (remote) in the persistence layer.
 */
object SampleData {

    private fun photo(seed: String, description: String = "") =
        TripPhoto(
            id = seed,
            url = "https://picsum.photos/seed/$seed/600/400",
            description = description
        )

    /**
     * One stop of a trip with its own date and the photos taken there.
     * [captions] maps the id of a photo to its description.
     */
    private fun place(
        name: String,
        date: String,
        vararg seeds: String,
        captions: Map<String, String> = emptyMap()
    ) = TripPlace(
        name = name,
        date = date,
        photos = seeds.map { seed -> photo(seed, captions[seed].orEmpty()) }
    )

    val users: List<User> = listOf(
        User(
            id = "u_daniela",
            username = "daniela",
            email = "daniela.melian102@alu.ulpgc.es",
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
            time = "14:00",
            // nicolas liked the first trip of daniela.
            likedBy = listOf("u_nicolas")
        ),
        Trip(
            id = "t_tenerife",
            name = "Tenerife",
            places = listOf(
                place("Santa Cruz", "02/02/2026", "tf1", "tf2", captions = mapOf("tf1" to "Hike up to Mount Teide.")),
                place("La Laguna", "03/02/2026", "tl1")
            ),
            authorId = "u_daniela",
            time = "09:30"
        ),
        Trip(
            id = "t_greece",
            name = "Greece",
            places = listOf(
                place("Athens", "20/01/2026", "gr1", "gr2", "gr3", captions = mapOf("gr1" to "The Acropolis at sunrise.")),
                place("Mykonos", "21/01/2026", "my1")
            ),
            authorId = "u_nicolas",
            time = "14:00",
            likedBy = listOf("u_daniela", "u_lucia", "u_sofia")
        ),
        Trip(
            id = "t_paris",
            name = "Paris",
            places = listOf(
                place("Paris", "11/12/2025", "pa1", "pa2", captions = mapOf("pa1" to "Croissants and the Seine.")),
                place("Versailles", "12/12/2025", "ve1")
            ),
            authorId = "u_lucia",
            time = "18:45",
            likedBy = listOf("u_nicolas", "u_daniela")
        ),
        Trip(
            id = "t_rome",
            name = "Rome",
            places = listOf(
                place("Rome", "03/11/2025", "ro1", "ro2", "ro3", captions = mapOf("ro1" to "Lost in the old town.")),
                place("Vatican City", "04/11/2025", "va1")
            ),
            authorId = "u_mark",
            time = "12:15"
        ),
        Trip(
            id = "t_tokyo",
            name = "Tokyo",
            places = listOf(
                place("Tokyo", "18/10/2025", "to1", "to2", captions = mapOf("to1" to "Neon nights in Shibuya.")),
                place("Hakone", "19/10/2025", "ha1")
            ),
            authorId = "u_sofia",
            time = "21:05",
            likedBy = listOf("u_daniela", "u_nicolas")
        ),
        Trip(
            id = "t_kyoto",
            name = "Kyoto",
            places = listOf(
                place("Kyoto", "18/12/2025", "ky1", "ky2", captions = mapOf("ky1" to "Bamboo forests and quiet temples.")),
                place("Nara", "19/12/2025", "na1")
            ),
            authorId = "u_pablo",
            time = "18:20"
        ),
        Trip(
            id = "t_berlin",
            name = "Berlin",
            places = listOf(
                place("Berlin", "05/10/2025", "be1", "be2", captions = mapOf("be1" to "Cold autumn walk by the Spree.")),
                place("Potsdam", "06/10/2025", "po1")
            ),
            authorId = "u_nicolas",
            time = "11:00"
        ),
        Trip(
            id = "t_amsterdam",
            name = "Amsterdam",
            places = listOf(
                place("Amsterdam", "20/01/2026", "am1", "am2", captions = mapOf("am1" to "Canals at golden hour.")),
                place("Utrecht", "21/01/2026", "ut1")
            ),
            authorId = "u_lucia",
            time = "16:40"
        ),
        Trip(
            id = "t_santorini",
            name = "Santorini",
            places = listOf(
                place("Oia", "25/09/2025", "sa1", "sa2", captions = mapOf("sa1" to "White houses and blue domes.")),
                place("Fira", "26/09/2025", "fi1")
            ),
            authorId = "u_sofia",
            time = "07:15"
        )
    )

    fun usersByIds(ids: List<String>): List<User> =
        ids.mapNotNull { id -> users.find { it.id == id } }

    fun initialState() = AppUiState(
        currentUserId = "u_daniela",
        users = users,
        trips = trips,
        query = ""
    )
}
