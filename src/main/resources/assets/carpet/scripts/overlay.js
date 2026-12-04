const geometry = require("math");
const modes = ["box", "sphere"];
let visible = [];
let jobs = new Set();
let ticking = false;

function __config() {
    return {commands: {
        "structure <structure>": "toggleStructure",
        "slime_chunks": ["toggle", "slime_chunks"],
        "portal coordinates": ["toggle", "portal_coordinates"],
        "portal links": ["toggle", "portal_links"],
        "<shape> <radius> following <entities>": ["shapeFollowing", 0xffffffff],
        "<shape> <radius> following <entities> <color>": "shapeFollowing",
        "<shape> <radius> at <entities>": ["shapeAt", 0xffffffff],
        "<shape> <radius> at <entities> <color>": "shapeAt",
        "<shape> clear": "clearShape", clear: "clear"
    }, arguments: {
        structure: {type: "identifier", suggest: plop().structures}, radius: {type: "int", min: 0, max: 1024, suggest: [128,24,32]},
        shape: {type: "term", options: modes}, color: {type: "teamcolor"}
    }};
}

function clear() { jobs.clear(); modes.forEach(clearShape); return 1; }
function clearShape(type) {
    const removed = visible.filter(shape => shape[0] === type);
    if (removed.length) draw_shape(removed.map(([kind, duration, options]) => [kind, 0, options]));
    visible = visible.filter(shape => shape[0] !== type);
    return 1;
}
function toggleStructure(structure) { return toggle("structure:" + structure); }
function toggle(name) {
    if (!jobs.delete(name)) jobs.add(name);
    start();
    return 1;
}

function shapeFollowing(type, radius, targets, color) { return addShapes(type, radius, targets, color, true); }
function shapeAt(type, radius, targets, color) { return addShapes(type, radius, targets, color, false); }
function addShapes(type, radius, targets, color, follow) {
    const user = player();
    const rgb = Array.isArray(color) ? color[1] : color;
    const line = Math.max(1, Math.floor(6-targets.length/2));
    const fill = rgb-Math.floor(250-100/(targets.length+1));
    const shapes = targets.map(target => {
        const center = follow ? [0,0,0] : pos(target);
        const options = type === "sphere" ? {center, radius} : {from: center.map(n => n-radius), to: center.map(n => n+radius)};
        Object.assign(options, {color: rgb, fill, line, dim: query(target, "dimension"), player: user});
        if (follow) options.follow = target;
        return [type, 72000, options];
    });
    if (shapes.length) draw_shape(shapes);
    visible = visible.concat(shapes);
    return 1;
}

function start() {
    if (!ticking) render();
}

function render() {
    ticking = jobs.size > 0;
    const user = player();
    if (!ticking || !user) { ticking = false; return; }
    const shapes = [];
    const position = pos(user);
    if (jobs.has("slime_chunks")) {
        let gx = Math.floor(position[0]/16)*16, gz = Math.floor(position[2]/16)*16;
        for (let dx = -6; dx <= 6; dx++) for (let dz = -6; dz <= 6; dz++) {
            let x = gx + dx*16, z = gz + dz*16;
            if (!in_slime_chunk(x, 0, z)) continue;
            let color = 0x1edc1e00 + Math.max(0,255-Math.floor(16*Math.hypot(dx,dz)));
            let a = [x,top("terrain", x, 0, z)+10,z];
            let b = [x+16,top("terrain", x+15, 0, z)+10,z];
            let c = [x+16,top("terrain", x+15, 0, z+15)+10,z+16];
            let d = [x,top("terrain", x, 0, z+15)+10,z+16];
            for (const [from,to] of [[a,b],[b,c],[c,d],[d,a],[a,c],[b,d]]) {
                shapes.push(["line", 15, {from, to, color, line: 3, player: user}]);
            }
        }
    }
    if (jobs.has("portal_coordinates") || jobs.has("portal_links")) addPortalShapes(shapes, user, position);
    for (const name of jobs) {
        if (name.startsWith("structure:")) addStructureShapes(shapes, user, position, name.substring(10));
    }
    if (shapes.length) mc.server.draw_shape(shapes);
    mc.server.schedule(10, render);
}

function addStructureShapes(shapes, user, position, structure) {
    const starts = new Map();
    for (let dx = -3; dx <= 3; dx++) for (let dz = -3; dz <= 3; dz++) {
        let nearby = [position[0]+16*dx, position[1], position[2]+16*dz];
        if (loaded_status(nearby) <= 0) continue;
        for (const start of structure_references(nearby, structure) || []) starts.set(start.join(","), start);
    }
    for (const start of starts.values()) {
        let bounds = structures(start)[structure.replace(/^minecraft:/, "")];
        if (!bounds) continue;
        shapes.push(["box", 15, {from: bounds[0], to: bounds[1].map(n => n+1), color: 0x00ffffff, fill: 0x00ffff12, player: user}]);
        let detail = structures(start, structure);
        if (!detail || !detail.pieces) continue;
        let distance = piece => geometry._euclidean_sq(piece[2].map((n, i) => (n+piece[3][i])/2), position);
        for (const piece of detail.pieces.sort((a,b) => distance(a)-distance(b)).slice(0, 6)) {
            shapes.push(["box", 15, {from: piece[2], to: piece[3].map(n => n+1), color: 0x42e0ffff, fill: 0xffffff22, player: user}]);
        }
    }
}

function __on_close() { clear(); }

function addPortalShapes(shapes, user, position) {
    const dimension = query(user, "dimension");
    if (dimension !== "overworld" && dimension !== "the_nether") return;
    const inNether = dimension === "the_nether";
    const targetDimension = inNether ? "overworld" : "the_nether";
    const scale = inNether ? 8 : 1/8;
    const look = inNether ? query(user, "trace", 10, "blocks", "exact") : position;
    if (!look) return;
    const destination = [look[0]*scale, look[1], look[2]*scale];
    if (jobs.has("portal_coordinates")) {
        if (inNether) {
            let x = Math.floor(destination[0])/8, z = Math.floor(destination[2])/8, y = look[1];
            shapes.push(["box", 15, {from: [x,y-1,z], to: [x+.125,y+1,z+.125], player: user}]);
            shapes.push(["label", 15, {pos: [look[0],y+.25,look[2]], text: destination.map(Math.floor).join(", "), player: user}]);
        } else {
            for (let dx = -5; dx <= 5; dx++) for (let dz = -5; dz <= 5; dz++) {
                let x = Math.floor(destination[0])+dx, z = Math.floor(destination[2])+dz;
                let west = x*8, north = z*8;
                shapes.push(["line", 15, {from: [west,0,north], to: [west,255,north], line: 2, player: user}]);
                shapes.push(["box", 15, {from: [west,0,north], to: [west+8,255,north+8], color: 0, fill: 0xffffff05, player: user}]);
                shapes.push(["label", 15, {pos: [west+4,1,north+4], text: [x,Math.floor(position[1]),z].join(", "), follow: user, snap: "y", player: user}]);
            }
        }
    }
    if (!jobs.has("portal_links")) return;
    const portals = in_dimension(targetDimension, () => poi(destination, inNether ? 128 : 16, "nether_portal", "any", true));
    const positions = new Set(portals.map(entry => entry[2].join(",")));
    const bases = portals.map(entry => entry[2]).filter(([x,y,z]) => !positions.has([x,y-1,z].join(",")));
    bases.sort((a,b) => geometry._euclidean_sq(a, destination) - geometry._euclidean_sq(b, destination));
    const drawn = new Set();
    for (const [x,y,z] of bases) {
        if ([[x-1,y,z],[x+1,y,z],[x,y,z-1],[x,y,z+1]].some(pos => drawn.has(pos.join(",")))) continue;
        let color = drawn.size ? 0x00999999 : 0x990099ff;
        drawn.add([x,y,z].join(","));
        let from = [look[0], look[1]+.5, look[2]];
        let to = [x/scale,y,z/scale];
        shapes.push(["line", 15, {from, to, color, line: 5, player: user}]);
        let distance = geometry._euclidean(from, to);
        if (distance > 3) {
            let label = from.map((n,i) => n+2*(to[i]-n)/distance);
            shapes.push(["label", 15, {pos: label, text: [x,y,z].join(", "), color, player: user}]);
        }
    }
}
