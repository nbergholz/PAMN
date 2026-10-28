package com.example.pamn.data

import com.example.pamn.data.model.AppUiState
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.TripPhoto
import com.example.pamn.data.model.User

/**
 * Sample data used to lay out the Explore and Profile screens.
 *
 * This is provisional data for the UI; it will be replaced by Room (local)
 * and Firebase (remote) in the persistence layer.
 */
object SampleData {

    private fun photo(seed: String) =
        TripPhoto(id = seed, url = "https://picsum.photos/seed/$seed/600/400")

    val users: List<User> = listOf(
        User(
            id = "u_daniela",
            username = "daniela",
            email = "daniela.melian102@alu.ulpgc.es",
            followerIds = listOf("u_nicolas", "u_lucia", "u_mark"),
            followingIds = listOf("u_nicolas", "u_sofia"),
            // pablo and eva asked to follow her, waiting for an answer.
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
            places = listOf("Las Palmas GC", "Tejeda", "Maspalomas"),
            authorId = "u_daniela",
            time = "14:00",
            date = "12/03/2026",
            photos = listOf(photo("gc1"), photo("gc2"), photo("gc3")),
            description = "Sunset walk at the Bufa."
        ),
        Trip(
            id = "t_tenerife",
            name = "Tenerife",
            places = listOf("Santa Cruz", "La Laguna"),
            authorId = "u_daniela",
            time = "09:30",
            date = "02/02/2026",
            photos = listOf(photo("tf1"), photo("tf2")),
            description = "Hike up to Mount Teide."
        ),
        Trip(
            id = "t_greece",
            name = "Greece",
            places = listOf("Athens", "Mykonos"),
            authorId = "u_nicolas",
            time = "14:00",
            date = "20/01/2026",
            photos = listOf(photo("gr1"), photo("gr2"), photo("gr3")),
            description = "The Acropolis at sunrise."
        ),
        Trip(
            id = "t_paris",
            name = "Paris",
            places = listOf("Paris", "Versailles"),
            authorId = "u_lucia",
            time = "18:45",
            date = "11/12/2025",
            photos = listOf(photo("pa1"), photo("pa2")),
            description = "Croissants and the Seine."
        ),
        Trip(
            id = "t_rome",
            name = "Rome",
            places = listOf("Rome", "Vatican City"),
            authorId = "u_mark",
            time = "12:15",
            date = "03/11/2025",
            photos = listOf(photo("ro1"), photo("ro2"), photo("ro3")),
            description = "Lost in the old town."
        ),
        Trip(
            id = "t_tokyo",
            name = "Tokyo",
            places = listOf("Tokyo", "Hakone"),
            authorId = "u_sofia",
            time = "21:05",
            date = "18/10/2025",
            photos = listOf(photo("to1"), photo("to2")),
            description = "Neon nights in Shibuya."
        ),
        Trip(
            id = "t_kyoto",
            name = "Kyoto",
            places = listOf("Kyoto", "Nara"),
            authorId = "u_pablo",
            time = "18:20",
            date = "18/12/2025",
            photos = listOf(photo("ky1"), photo("ky2")),
            description = "Bamboo forests and quiet temples."
        ),
        Trip(
            id = "t_berlin",
            name = "Berlin",
            places = listOf("Berlin", "Potsdam"),
            authorId = "u_nicolas",
            time = "11:00",
            date = "05/10/2025",
            photos = listOf(photo("be1"), photo("be2")),
            description = "Cold autumn walk by the Spree."
        ),
        Trip(
            id = "t_amsterdam",
            name = "Amsterdam",
            places = listOf("Amsterdam", "Utrecht"),
            authorId = "u_lucia",
            time = "16:40",
            date = "20/01/2026",
            photos = listOf(photo("am1"), photo("am2")),
            description = "Canals at golden hour."
        ),
        Trip(
            id = "t_santorini",
            name = "Santorini",
            places = listOf("Oia", "Fira"),
            authorId = "u_sofia",
            time = "07:15",
            date = "25/09/2025",
            photos = listOf(photo("sa1"), photo("sa2")),
            description = "White houses and blue domes."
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
