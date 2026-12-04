let points = [];
let selected = 0;
let interpolationMode = "catmull_rom";
let variance = null;
let playback = null;
let preview = null;
let syncPlayback = false;
let pathDimension = null;
let markers = [];

function __config() {
    const commands = {
        "": "help", "add <seconds>": "add", "prepend <seconds>": "prepend",
        "duration <seconds>": "duration", "select <point>": "select",
        "save_as <name>": "saveAs", "load <name>": "loadPath",
        "interpolation <interpolation>": ["setInterpolation", null],
        "interpolation gauss": "gauss",
        "interpolation gauss <seconds>": "gauss",
        "repeat <seconds> <last_delay>": "repeat",
        "stretch <factor>": "stretch"
    };
    for (const [command, callback] of Object.entries({
        start: "start", clear: "clear", select: "selectNearest", place_player: "placePlayer",
        move: "move", split_point: "splitPoint", delete_point: "deletePoint", trim_path: "trimPath",
        transpose: "transpose", play: "play", show: "show", hide: "hide",
        prefer_smooth_play: "preferSmooth", prefer_synced_play: "preferSynced"
    })) commands[command] = callback;
    return {commands, arguments: {
        seconds: {type: "float", min: 0.01}, last_delay: {type: "float", min: 0.01},
        name: {type: "string"}, interpolation: {type: "term", options: ["linear","catmull_rom"]},
        factor: {type: "int", min: 25, max: 400}, point: {type: "int", min: 1}
    }};
}

function help() { console.log("Camera paths: start, add, select, show, play, save_as and load. Sneak to stop playback."); return 1; }
function current() {
    const user = player();
    if (!user) throw new Error("The camera command requires a player");
    const position = query(user, "location");
    position[1] += query(user, "eye_height");
    return position;
}
function point() {
    if (!points[selected]) throw new Error("Start a path first");
    return points[selected];
}
function clear() { hide(); points = []; selected = 0; playback = null; pathDimension = null; return 1; }
function start() {
    const position = current();
    clear();
    pathDimension = current_dimension();
    points.push({position, duration: 0, type: "sharp"});
    show();
    return 1;
}
function add(seconds) {
    point();
    points.push({position: current(), duration: seconds});
    selected = points.length-1;
    return pathChanged();
}
function prepend(seconds) {
    point();
    points[0].duration = seconds;
    points.unshift({position: current(), duration: 0});
    selected = 0;
    return pathChanged();
}
function move() { point().position = current(); return pathChanged(); }
function duration(seconds) { if (selected < 1) return 0; point().duration = seconds; return pathChanged(); }
function select(index) { if (!points[index-1]) return 0; selected = index-1; updateMarkers(); return selected+1; }
function selectNearest() {
    const position = current();
    let distance = Infinity;
    points.forEach((item, index) => {
        let d = item.position.slice(0,3).reduce((sum, value, axis) => sum + (value-position[axis])**2, 0);
        if (d < distance) { distance = d; selected = index; }
    });
    updateMarkers();
    return points.length ? selected+1 : 0;
}
function deletePoint() {
    point();
    points.splice(selected, 1);
    selected = Math.max(0, Math.min(selected, points.length-1));
    if (points.length) points[0].duration = 0;
    return pathChanged();
}
function splitPoint() {
    if (selected < 1) return 0;
    const time = point().duration/2;
    const position = interpolate(selected, .5);
    point().duration = time;
    points.splice(selected, 0, {position, duration: time});
    return pathChanged();
}
function trimPath() { point(); points.splice(selected+1); return pathChanged(); }
function stretch(factor) { for (const item of points) item.duration *= factor/100; return pathChanged(); }
function repeat(times, lastDelay) {
    times = Math.floor(times);
    if (!points.length || times < 1 || points.length * (times+1) > 10000) return 0;
    const path = points.slice();
    for (let i=0; i<times; i++) for (let j=0; j<path.length; j++) {
        points.push({position: path[j].position.slice(), duration: j ? path[j].duration : lastDelay, type: path[j].type});
    }
    return pathChanged();
}
function transpose() {
    point();
    const delta = current().slice(0,3).map((value, index) => value - points[0].position[index]);
    for (const item of points) item.position = item.position.map((value, index) => value + (delta[index] || 0));
    return pathChanged();
}
function setInterpolation(mode, deviation) { interpolationMode = mode; variance = deviation; return pathChanged(); }
function gauss(seconds = null) { return setInterpolation("gauss", seconds); }
function preferSmooth() { syncPlayback = false; return 1; }
function preferSynced() { syncPlayback = true; return 1; }

function angleNear(origin, angle) { return origin + ((angle-origin)%360+540)%360-180; }

function gaussianPosition(index, t) {
    const time = points.slice(0,index).reduce((sum, point) => sum + point.duration, 0)+t*points[index].duration;
    const origin = points[index-1].position;
    const total = [0,0,0,0,0];
    let sum = 0, elapsed = 0;
    points.forEach((point, i) => {
        elapsed += point.duration;
        let spacing = i === 0 ? points[1].duration : i === points.length-1 ? point.duration : (point.duration+points[i+1].duration)/2;
        let sigma = Math.max(.001, variance == null ? .6*spacing : variance);
        let weight = Math.exp(-((time-elapsed)**2)/(2*sigma*sigma));
        sum += weight;
        for (let axis=0; axis<5; axis++) total[axis] += weight*(axis < 3 ? point.position[axis] : angleNear(origin[axis], point.position[axis]));
    });
    return sum ? total.map(value => value/sum) : origin.slice();
}

function interpolate(index, t) {
    const a = points[index-1].position, b = points[index].position;
    if (interpolationMode === "gauss") return gaussianPosition(index, t);
    if (interpolationMode === "linear") return a.map((value, axis) => value + ((axis < 3 ? b[axis] : angleNear(value,b[axis]))-value)*t);
    const before = points[Math.max(0,index-2)].position, after = points[Math.min(points.length-1,index+1)].position;
    return a.map((value, axis) => {
        let end = b[axis], first = before[axis], last = after[axis];
        if (axis >= 3) {
            end = angleNear(value, end);
            first = angleNear(value, first);
            last = angleNear(end, last);
        }
        return .5*((2*value)+(-first+end)*t+(2*first-5*value+4*end-last)*t*t+
            (-first+3*value-3*end+last)*t*t*t);
    });
}

function placePlayer() { return teleport(point().position); }
function teleport(position) {
    const user = player();
    if (!user || query(user,"dimension") !== pathDimension) return 0;
    const location = position.slice();
    location[1] -= query(user, "eye_height");
    modify(user, "location", location);
    return 1;
}
function play() {
    if (points.length < 2 || !player()) return 0;
    playback = {startTime: Date.now(), elapsed: 0, segment: 1, passed: 0};
    const state = playback;
    renderFrame(state);
    return 1;
}
function renderFrame(state) {
    if (playback !== state) return;
    if (!player() || query(player(), "dimension") !== pathDimension || query(player(), "sneaking")) { playback = null; return; }
    const time = syncPlayback ? (Date.now()-state.startTime)/1000 : state.elapsed++/20;
    while (points[state.segment] && time > state.passed + points[state.segment].duration) {
        state.passed += points[state.segment++].duration;
    }
    if (state.segment >= points.length) {
        teleport(points[points.length-1].position);
        playback = null;
        return;
    }
    const duration = points[state.segment].duration;
    teleport(interpolate(state.segment, duration === 0 ? 1 : (time-state.passed)/duration));
    mc.server.schedule(1, () => renderFrame(state));
}
function show() {
    if (!points.length || !player() || query(player(), "dimension") !== pathDimension) return 0;
    if (preview) return 1;
    const state = {};
    preview = state;
    updateMarkers();
    drawPath(state);
    return 1;
}
function removeMarkers() {
    for (const marker of markers) modify(marker, "remove");
    markers = [];
}

function hide() { preview = null; removeMarkers(); return 1; }

function updateMarkers() {
    removeMarkers();
    if (!preview || !points.length) return;
    in_dimension(pathDimension, () => {
        let elapsed = 0;
        markers = points.map((point, i) => {
            elapsed += point.duration;
            let caption = i === 0 ? "1: Start" : (i+1) + ": " + elapsed.toFixed(1) + "s";
            if (i === selected && i) caption += " (" + point.duration.toFixed(1) + "s current segment)";
            let marker = create_marker(caption, point.position, "observer");
            if (i === selected) modify(marker, "effect", "glowing", 72000, 0, false, false);
            return marker;
        });
    });
}

function pathChanged() { playback = null; updateMarkers(); return 1; }

function __on_player_attacks_entity(user, entity) {
    if (!preview || query(entity, "type") !== "armor_stand") return;
    const id = query(entity, "uuid");
    const index = markers.findIndex(marker => query(marker, "uuid") === id);
    if (index >= 0) { selected = index === selected ? -1 : index; updateMarkers(); }
}
function drawPath(state) {
    if (preview !== state || !points.length || !player() || query(player(), "dimension") !== pathDimension) return;
    let shapes = [];
    for (let i = 0; i < points.length; i++) {
        let center = points[i].position.slice(0,3);
        shapes.push(["sphere", 25, {center, radius: .12, color: i===selected ? 0xffcc44ff : 0x55ccffff, player: player()}]);
        if (i) {
            for (let j=0; j<8; j++) shapes.push(["line", 25, {
                from: interpolate(i,j/8).slice(0,3), to: interpolate(i,(j+1)/8).slice(0,3), player: player(), color: 0x55ccffff
            }]);
        }
    }
    mc.server.draw_shape(shapes);
    mc.server.schedule(20, () => drawPath(state));
}
function __on_close() { playback = null; hide(); }

function saveAs(name) {
    if (!points.length) return 0;
    let frames = 0;
    const encoded = points.map(point => {
        frames += Math.round(point.duration * 60);
        return {pos: point.position, duration: frames, type: point.type || "smooth"};
    });
    const saved = {points: encoded, interpolation: interpolationMode};
    if (variance != null) saved.variance = variance;
    return write_file(name, "nbt", encode_nbt(saved, true)) ? 1 : 0;
}
function loadPath(name) {
    const saved = parse_nbt(read_file(name, "nbt"));
    if (!saved || !Array.isArray(saved.points) || !saved.points.length ||
        saved.points.some(point => !Array.isArray(point.pos) || point.pos.length !== 5)) return 0;
    const loaded = [];
    let frames = 0;
    for (const point of saved.points) {
        if (!Number.isFinite(point.duration) || point.duration < frames) return 0;
        loaded.push({position: point.pos, duration: (point.duration-frames)/60, type: point.type});
        frames = point.duration;
    }
    clear();
    points = loaded;
    pathDimension = current_dimension();
    setInterpolation(saved.interpolation || "catmull_rom", saved.variance);
    return show();
}
