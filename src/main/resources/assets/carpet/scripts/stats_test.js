function __on_statistic(player, category, event, value) {
    print("__on_statistic(player, category, event, value) ->");
    print("   [" + [player, category, event, value].map(String).join(", ") + "]");
}
