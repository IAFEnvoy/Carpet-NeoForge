const displays = ["item_pickup", "velocity", "portal_cooldown", "despawn_timer", "health", "pathfinding", "xpstack", "drowning"];
const aspects = ["iron_golem_spawning", "buddy_detection", "hostile_detection", "breeding"];
const hostileRanges = {drowned: 8, evoker: 12, husk: 8, illusioner: 12, pillager: 15, ravager: 12, vex: 8,
    vindicator: 10, zoglin: 10, zombie: 8, zombie_villager: 8};
const foods = {bread: 4, potato: 1, carrot: 1, beetroot: 1};
const active = new Set();
let positions = new Map();
let interval = 10;
let alpha = 8;
let showBoxes = true;
let ticking = false;

function __config() {
    return {commands: {
        "": "help", clear: "clear", toggle_boxes: "toggleBoxes",
        "<display>": "toggle", "villager <aspect>": "toggleVillager",
        "villager hostile_detection <hostile>": "toggleHostile",
        "update_frequency <ticks>": "setInterval", "transparency <alpha>": "setAlpha"
    }, arguments: {
        display: {type: "term", options: displays}, aspect: {type: "term", options: aspects},
        ticks: {type: "int", min: 0, max: 100}, alpha: {type: "int", min: 0, max: 255},
        hostile: {type: "term", options: Object.keys(hostileRanges)}
    }};
}

function help() { console.log("Toggle a display: " + displays.join(", ") + ". Villager displays: " + aspects.join(", ")); return 1; }
function clear() { active.clear(); positions.clear(); return 1; }
function toggleBoxes() { showBoxes = !showBoxes; return 1; }
function setInterval(ticks) { interval = ticks; return 1; }
function setAlpha(value) { alpha = value; return 1; }
function toggleVillager(aspect) { return toggle("villager " + aspect); }
function toggleHostile(type) {
    for (const feature of active) if (feature.startsWith("hostile ") && feature !== "hostile " + type) active.delete(feature);
    return toggle("hostile " + type);
}
function toggle(display) {
    if (!active.delete(display)) active.add(display);
    if (!ticking && active.size) render();
    return 1;
}

function scene(entity, type, display, location, shapes, user) {
    if (display === "velocity") {
        let previous = positions.get(query(entity, "id"));
        if (!previous) return null;
        let speed = location.map((n,i) => (n-previous[i])*20/Math.max(1,interval));
        return speed.some(n => n) ? speed.map(n => n.toFixed(3)).join(", ") + " blocks/s" : null;
    }
    if (display === "health") return query(entity, "health");
    if (display === "portal_cooldown" || display === "despawn_timer") return query(entity, display) || null;
    if (display === "xpstack" && type === "experience_orb") {
        let count = parse_nbt(query(entity, "nbt")).Count;
        return count > 1 ? count : null;
    }
    if (display === "drowning" && type === "zombie") {
        let tag = parse_nbt(query(entity, "nbt"));
        let w = query(entity, "width")/2, y = query(entity, "eye_height")-.111;
        box(shapes, user, entity, [-w,y,-w], [w,y,w], 0x00bbbb00);
        if (tag.DrownedConversionTime > 0) return "converting in " + tag.DrownedConversionTime;
        if (tag.InWaterTime > 0 && tag.InWaterTime < 600) return "starts in " + (600-tag.InWaterTime);
    }
    if (display === "item_pickup") {
        let w = query(entity, "width")/2, h = query(entity, "height");
        let extension = type === "player" ? .5 : 0;
        let from = [-1-w,-extension,-1-w], to = [1+w,h+extension,1+w];
        let mount = type === "player" ? query(entity,"mount") : null;
        if (mount) {
            let offset = pos(mount).map((n,i) => n-location[i]);
            let half = query(mount,"width")/2;
            from = [-1+Math.min(-w,offset[0]-half), Math.min(0,offset[1]), -1+Math.min(-w,offset[2]-half)];
            to = [1+Math.max(w,offset[0]+half), Math.max(h,offset[1]+query(mount,"height")), 1+Math.max(w,offset[2]+half)];
        }
        if (showBoxes) box(shapes, user, entity, from, to, type === "player" ? 0xffaa0000 : 0xffff0000);
        let center = from.map((n,i) => location[i]+(n+to[i])/2);
        let range = to.map((n,i) => (n-from[i])/2);
        for (const item of entity_area("item", center, range)) {
            if (query(item,"id") !== query(entity,"id")) line(shapes, user, location, pos(item), 0xffff00ff);
        }
    }
    if (display === "pathfinding") {
        for (const [block, node, penalty, closed] of query(entity, "path") || []) {
            let point = pos(block), color = penalty ? 0x88000000 : 0x00880000;
            shapes.push(["box", interval+2, {from: point, to: [point[0]+1,point[1]+.1+.01*penalty,point[2]+1],
                color: color+255, fill: color+alpha, player: user}]);
            if (penalty) shapes.push(["label", interval+2, {pos: point.map(n => n+.5), text: node + ": " + penalty,
                color: color+255, player: user}]);
        }
    }
    if (type === "villager") return villagerScene(entity, display, location, shapes, user);
    return null;
}

function box(shapes, user, entity, from, to, color) {
    shapes.push(["box", interval+2, {from, to, follow: entity, color: color+255, fill: color+alpha, player: user}]);
}

function line(shapes, user, from, to, color) {
    shapes.push(["line", interval+2, {from, to, color, player: user}]);
}

function villagerScene(entity, display, location, shapes, user) {
    if (display === "villager iron_golem_spawning") {
        if (showBoxes) {
            box(shapes, user, entity, [-8,-6,-8], [9,7,9], 0x00dd0000);
            box(shapes, user, entity, [-16,-16,-16], [16,16,16], 0xdddddd00);
        }
        for (const golem of entity_area("iron_golem", location, [16,16,16])) line(shapes, user, location, pos(golem), 0xddddddff);
        let memory = query(entity, "brain", "golem_detected_recently");
        let sleep = query(entity, "brain", "last_slept");
        let tick = system_info("world_time");
        return "golem timer " + (memory ? memory[1] : 0) + ", slept " + (sleep == null ? "never" : tick-sleep)
            + ", next attempt in " + (100-tick%100);
    }
    if (display === "villager buddy_detection") {
        if (showBoxes) box(shapes, user, entity, [-10,-10,-10], [10,10,10], 0x65432100);
        let nearby = entity_area("villager", entity, [10,10,10]);
        for (const buddy of nearby) if (query(buddy, "id") !== query(entity, "id")) line(shapes, user, location, pos(buddy), 0xffff00ff);
        return nearby.length + " villagers";
    }
    if (display === "villager hostile_detection" || display.startsWith("hostile ")) {
        let radius = hostileRanges[display.substring(8)];
        if (radius && showBoxes) shapes.push(["sphere", interval+2, {center: [0,0,0], radius, follow: entity,
            color: 0x88000055, fill: 0x88000000+alpha, player: user}]);
        let hostile = query(entity, "brain", "nearest_hostile");
        if (!hostile) return "peaceful";
        line(shapes, user, location, pos(hostile), 0xff0000ff);
        return query(hostile, "type");
    }
    if (display === "villager breeding") {
        let home = query(entity, "brain", "home");
        if (home && home[0] === query(entity, "dimension")) {
            line(shapes, user, location, home[1].map(n => n+.5), 0xffffaaff);
        }
        let food = 0;
        for (const stack of inventory_get(entity) || []) if (stack) food += (foods[stack[0]] || 0)*stack[1];
        return (home ? "has home" : "no home") + ", " + Math.floor(food/12) + " food portions, age " + query(entity, "breeding_age");
    }
    return null;
}

function render() {
    const user = player();
    ticking = user != null && active.size > 0;
    if (!ticking) return;
    const shapes = [];
    const nextPositions = new Map();
    for (const entity of entity_area("valid", user, [48,48,48])) {
        let type = query(entity, "type");
        let location = pos(entity);
        let lines = [];
        for (const display of active) {
            let value = scene(entity, type, display, location, shapes, user);
            if (value != null) lines.push(display + ": " + String(value));
        }
        nextPositions.set(query(entity, "id"), location);
        lines.forEach((line,i) => shapes.push(["label", interval+2, {
            pos: [0,query(entity, "height")+.4+i*.25,0], text: line, follow: entity, player: user
        }]));
    }
    positions = nextPositions;
    if (shapes.length) mc.server.draw_shape(shapes);
    mc.server.schedule(interval, render);
}
