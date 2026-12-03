package com.rajsv.exitsense.navigation

sealed class Screen(val route: String) {

    // Auth Screens
    object Login : Screen("login")
    object SignUp : Screen("signup")

    // Splash Screen
    object Splash : Screen("splash")

    // Main Screens (Bottom Navigation)
    object Home : Screen("home")
    object Items : Screen("items")
    object Locations : Screen("locations")
    object History : Screen("history")
    object Statistics : Screen("statistics")
    object Settings : Screen("settings")

    // Secondary Screens
    object AddItem : Screen("add_item?name={name}") {
        fun createRoute(name: String? = null): String {
            return if (!name.isNullOrBlank()) {
                "add_item?name=" + java.net.URLEncoder.encode(name, "UTF-8")
            } else {
                "add_item"
            }
        }
    }
    object EditItem : Screen("edit_item/{itemId}") {
        fun createRoute(itemId: String) = "edit_item/$itemId"
    }

    object AddLocation : Screen("add_location")
    object EditLocation : Screen("edit_location/{locationId}") {
        fun createRoute(locationId: String) = "edit_location/$locationId"
    }

    object ItemDetail : Screen("item_detail/{itemId}") {
        fun createRoute(itemId: String) = "item_detail/$itemId"
    }

    object LocationDetail : Screen("location_detail/{locationId}") {
        fun createRoute(locationId: String) = "location_detail/$locationId"
    }

    // AI Assistant Screen
    object Assistant : Screen("assistant")

    // AI Gateway Settings Screen
    object AiSettings : Screen("ai_settings")

    // Private Debug-Only Developer Tools Screen
    object DeveloperTools : Screen("developer_tools")

    // Tourist Safety Screen
    object TouristSafety : Screen("tourist_safety")

    // Digital Tourist ID Screen
    object TouristId : Screen("tourist_id")

    // Recovery Network (Lost & Found) Screens
    object RecoveryFeed : Screen("recovery_feed")
    object CreateRecoveryPost : Screen("recovery_create_post?postId={postId}") {
        fun createRoute(postId: String? = null): String {
            return if (!postId.isNullOrBlank()) {
                "recovery_create_post?postId=" + java.net.URLEncoder.encode(postId, "UTF-8")
            } else {
                "recovery_create_post"
            }
        }
    }
    object RecoveryPostDetail : Screen("recovery_post_detail/{postId}") {
        fun createRoute(postId: String) = "recovery_post_detail/${java.net.URLEncoder.encode(postId, "UTF-8")}"
    }
    object RecoveryConversations : Screen("recovery_conversations")
    object RecoveryChat : Screen("recovery_chat/{conversationId}") {
        fun createRoute(conversationId: String) = "recovery_chat/${java.net.URLEncoder.encode(conversationId, "UTF-8")}"
    }
}

// Bottom Navigation Items
enum class BottomNavItem(
    val screen: Screen,
    val title: String,
    val iconName: String
) {
    HOME(Screen.Home, "Home", "home"),
    ITEMS(Screen.Items, "Items", "items"),
    LOCATIONS(Screen.Locations, "Places", "locations"),
    HISTORY(Screen.History, "History", "history"),
    SETTINGS(Screen.Settings, "Settings", "settings")
}