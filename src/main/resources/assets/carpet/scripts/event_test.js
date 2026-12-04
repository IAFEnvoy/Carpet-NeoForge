function __config() {
    return {scope: "global", stay_loaded: false};
}

const events = [
    "player_jumps", "player_deploys_elytra", "player_wakes_up", "player_escapes_sleep",
    "player_rides", "player_uses_item", "player_clicks_block", "player_right_clicks_block",
    "player_breaks_block", "player_interacts_with_entity", "player_attacks_entity",
    "player_starts_sneaking", "player_stops_sneaking", "player_starts_sprinting", "player_stops_sprinting",
    "player_releases_item", "player_finishes_using_item", "player_drops_item", "player_drops_stack",
    "player_interacts_with_block", "player_placing_block", "player_places_block", "player_takes_damage",
    "player_deals_damage", "player_dies", "player_respawns", "player_changes_dimension", "player_connects",
    "player_disconnects", "player_message", "player_command", "player_chooses_recipe", "player_switches_slot",
    "player_swaps_hands", "player_picks_up_item", "player_trades", "player_swings_hand", "explosion", "explosion_outcome"
];

function __on_start() {
    console.log("Event test starting");
    events.forEach(event => {
        if (mc.events.exists(event)) mc.events.on(event, function () {
            console.log(event + " [" + Array.from(arguments, String).join(", ") + "]");
        });
    });
}

function __on_close() { console.log("Event test closing"); }
