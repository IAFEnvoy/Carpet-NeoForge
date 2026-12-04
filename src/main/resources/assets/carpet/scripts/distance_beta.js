const distanceMath = require("math");
const modes = ["chat", "line", "centered_sphere", "box"];
let start = null;
let mode = "chat";
let assist = null;
let drawn = [];
let rendering = false;

function __config() {
    return {commands: {
        "from <start>": "setStart", "from <start> to <end>": "measureBetween", "to <end>": "measure",
        "clear": "clear", "clear last": "clearLast", "display <mode>": "setMode",
        "assist <assist>": "setAssist", "assist none": ["setAssist", null]
    }, arguments: {
        start: {type: "location"}, end: {type: "location"},
        mode: {type: "term", options: modes}, assist: {type: "block", suggest: ["brown_carpet"]}
    }};
}

function setStart(position) {
    start = position;
    print(player(), format("gi Initial point set to: ", "g " + position.join(", "), teleportLink(position)));
    return 1;
}

function setMode(display) { mode = display; print(player(), "Set display mode to " + display); return 1; }
function setAssist(block) { assist = block == null ? null : String(block); return 1; }

function hide(shapes) {
    if (shapes.length) draw_shape(shapes.map(([shape, duration, options]) => [shape, 0, options]));
}

function clear() { drawn.forEach(hide); drawn = []; return 1; }
function clearLast() {
    const shapes = drawn.pop();
    if (!shapes) return 0;
    hide(shapes);
    return 1;
}

function measureBetween(from, to) { setStart(from); return measure(to); }

function teleportLink(point) { return "!/tp " + point.map(n => n.toFixed(6)).join(" "); }

function measure(end) {
    if (!start) { console.log("Choose a starting point with /distance_beta from"); return 0; }
    const user = player();
    const lengths = [distanceMath._euclidean(start, [end[0], start[1], end[2]]),
        distanceMath._manhattan(start, end), distanceMath._euclidean(start, end)];
    const labels = ["Cylindrical", "Manhattan", "Euclidean"];
    if (mode === "chat") {
        print(user, format("w Distance between ", "c " + start.join(", "), teleportLink(start),
            "w  and ", "c " + end.join(", "), teleportLink(end),
            "w \n" + labels.map((label, i) => label + ": " + distanceMath._round(lengths[i], .001)).join("\n")));
        return 1;
    }
    const from = [start[0], start[1]+.07, start[2]], to = [end[0], end[1]+.07, end[2]];
    const dim = current_dimension();
    const target = {dim, player: user};
    const shapes = [["line", 40, Object.assign({from, to, line: 5, color: 0x88888888}, target)]];
    if (mode === "centered_sphere" && lengths[2] > 0) shapes.push(["sphere", 40, Object.assign({center: from, radius: lengths[2]}, target)]);
    if (mode === "box") shapes.push(["box", 40, Object.assign({from, to}, target)]);
    const pos = [end[0], end[1]+.2, end[2]];
    labels.forEach((label, i) => {
        shapes.push(["label", 40, Object.assign({pos, height: i, align: "right", indent: -1.5, text: label + ":"}, target)]);
        shapes.push(["label", 40, Object.assign({pos, height: i, align: "left", text: String(distanceMath._round(lengths[i], .001))}, target)]);
    });
    drawn.push(shapes);
    if (rendering) draw_shape(shapes);
    else render();
    return 1;
}

function render() {
    rendering = drawn.length > 0;
    if (!rendering) return;
    for (const shapes of drawn) mc.server.draw_shape(shapes);
    mc.server.schedule(20, render);
}

function __on_player_places_block(player, item, hand, block) {
    if (!assist || assist !== String(block)) return;
    const [x,y,z] = pos(block);
    const position = [x+.5,y,z+.5];
    if (start == null || query(player, "sneaking")) setStart(position);
    else measure(position);
}

function __on_player_uses_item(player, item, hand) {
    if (!assist || hand !== "mainhand" || !item || assist !== item[0]) return;
    if (query(player, "sneaking")) {
        mode = modes[(modes.indexOf(mode)+1)%modes.length];
        display_title(player, "actionbar", format("w Distance mode: ", "e " + mode));
    } else clearLast();
}
