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
     * One stop of a trip with the photos taken there. [captions] maps the
     * id of a photo to the description shown with it.
     */
    private fun place(
        name: String,
        vararg seeds: String,
        captions: Map<String, String> = emptyMap()
    ) = TripPlace(
        name = name,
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
                    "Las Palmas GC", "gc1", "gc2", "gc3",
                    captions = mapOf("gc1" to "Sunset walk at the Bufa.")
                ),
                place("Tejeda", "td1", "td2", captions = mapOf("td1" to "Roque Nublo hike.")),
                place("Maspalomas", "mp1")
            ),
            authorId = "u_daniela",
            time = "14:00",
            date = "12/03/2026"
        ),
        Trip(
            id = "t_tenerife",
            name = "Tenerife",
            places = listOf(
                place("Santa Cruz", "tf1", "tf2", captions = mapOf("tf1" to "Hike up to Mount Teide.")),
                place("La Laguna", "tl1")
            ),
            authorId = "u_daniela",
            time = "09:30",
            date = "02/02/2026"
        ),
        Trip(
            id = "t_greece",
            name = "Greece",
            places = listOf(
                place("Athens", "gr1", "gr2", "gr3", captions = mapOf("gr1" to "The Acropolis at sunrise.")),
                place("Mykonos", "my1")
            ),
            authorId = "u_nicolas",
            time = "14:00",
            date = "20/01/2026"
        ),
        Trip(
            id = "t_paris",
            name = "Paris",
            places = listOf(
                place("Paris", "pa1", "pa2", captions = mapOf("pa1" to "Croissants and the Seine.")),
                place("Versailles", "ve1")
            ),
            authorId = "u_lucia",
            time = "18:45",
            date = "11/12/2025"
        ),
        Trip(
            id = "t_rome",
            name = "Rome",
            places = listOf(
                place("Rome", "ro1", "ro2", "ro3", captions = mapOf("ro1" to "Lost in the old town.")),
                place("Vatican City", "va1")
            ),
            authorId = "u_mark",
            time = "12:15",
            date = "03/11/2025"
        ),
        Trip(
            id = "t_tokyo",
            name = "Tokyo",
            places = listOf(
                place("Tokyo", "to1", "to2", captions = mapOf("to1" to "Neon nights in Shibuya.")),
                place("Hakone", "ha1")
            ),
            authorId = "u_sofia",
            time = "21:05",
            date = "18/10/2025"
        ),
        Trip(
            id = "t_kyoto",
            name = "Kyoto",
            places = listOf(
                place("Kyoto", "ky1", "ky2", captions = mapOf("ky1" to "Bamboo forests and quiet temples.")),
                place("Nara", "na1")
            ),
            authorId = "u_pablo",
            time = "18:20",
            date = "18/12/2025"
        ),
        Trip(
            id = "t_berlin",
            name = "Berlin",
            places = listOf(
                place("Berlin", "be1", "be2", captions = mapOf("be1" to "Cold autumn walk by the Spree.")),
                place("Potsdam", "po1")
            ),
            authorId = "u_nicolas",
            time = "11:00",
            date = "05/10/2025"
        ),
        Trip(
            id = "t_amsterdam",
            name = "Amsterdam",
            places = listOf(
                place("Amsterdam", "am1", "am2", captions = mapOf("am1" to "Canals at golden hour.")),
                place("Utrecht", "ut1")
            ),
            authorId = "u_lucia",
            time = "16:40",
            date = "20/01/2026"
        ),
        Trip(
            id = "t_santorini",
            name = "Santorini",
            places = listOf(
                place("Oia", "sa1", "sa2", captions = mapOf("sa1" to "White houses and blue domes.")),
                place("Fira", "fi1")
            ),
            authorId = "u_sofia",
            time = "07:15",
            date = "25/09/2025"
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
