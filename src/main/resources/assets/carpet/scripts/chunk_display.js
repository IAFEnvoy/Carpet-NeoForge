const refreshInterval = 100;
const colors = {
    0: [0xcccccc00,0x11111100], 1: [0xffcc0000,0xbbaa0000], 2: [0xff000000,0x88000000], 3: [0xaadd0000,0x66990000],
    full: [0xbbbbbb00,0x88888800], heightmaps: [0x33333300,0x22222200], spawn: [0x00333300,0x00222200],
    light_gen: [0x55550000,0x44440000], features: [0x88bb2200,0x66882200], liquid_carvers: [0x65432100,0x54321000],
    carvers: [0x33003300,0x22002200], surface: [0x33330000,0x22220000], noise: [0x33000000,0x22002200],
    biomes: [0x00330000,0x00220000], structure_references: [0x00003300,0x00002200],
    structure_starts: [0x66666600,0x22222200], empty: [0xff888800,0xdd444400],
    player_loading: [0x0000dd00,0x00008800], player_simulation: [0x0000dd00,0x00008800],
    player_spawn: [0x0000dd00,0x00008800], portal: [0xaa00aa00,0xaa00aa00], dragon: [0xaa008800,0xaa008800],
    forced: [0xaabbff00,0x8899aa00], ender_pearl: [0xaa00aa00,0xaa00aa00], unknown: [0xff55ff00,0xff99ff00]
};
const missing = [0xffffff00,0xffffff00];
let setup = null;

function __config() {
    return {commands: {
        "<dimension> <radius>": "setupTracker",
        "<dimension> <radius> <center>": "setupTracker", clear: "clear"
    }, arguments: {
        radius: {type: "int", min: 8, max: 64, suggest: [16]},
        center: {type: "columnpos"}
    }};
}

function setupTracker(dimension, radius, center = null) {
    const user = player();
    if (!user) return 0;
    const plot = current_dimension();
    const target = String(dimension).replace(/^minecraft:/, "");
    const multiplier = target === plot ? 1 : target === "the_nether" ? 1/8 : target === "the_end" ? 0 : 8;
    const [x,y,z] = pos(user).map(Math.floor);
    const origin = center || [x*multiplier, z*multiplier];
    clear();
    const current = {userName: query(user, "name"), plot, dimension, radius, origin, height: y+15, cache: new Map()};
    setup = current;
    print(user, target + " around " + origin.join(", ") + " with radius " + radius + " (" + (2*radius+1)**2 + " chunks)");
    render(current);
    return 1;
}

function clear() {
    if (setup) {
        const previous = setup;
        setup = null;
        const user = player(previous.userName);
        if (user) in_dimension(previous.plot, () => {
            const shapes = Array.from(previous.cache.values(), entry => tile(previous, user, entry.x, entry.z, entry.status, 0));
            if (shapes.length) draw_shape(shapes);
        });
    }
    return 1;
}

function tile(current, user, x, z, status, duration) {
    const color = (colors[status] || missing)[(x+z)&1]+128;
    return ["box", duration, {from: [x/2,current.height,z/2], to: [(x+1)/2,current.height,(z+1)/2],
        fill: color, color: 0xffffff00, follow: user, snap: "xz", player: user}];
}

function render(current) {
    if (setup !== current) return;
    const user = player(current.userName);
    if (!user) { setup = null; return; }
    const held = query(user, "holds");
    const showActivity = held && held[0] === "redstone_torch";
    const now = tick_time();
    const changes = in_dimension(current.dimension, () => {
        const result = [];
        for (let x = -current.radius; x <= current.radius; x++) for (let z = -current.radius; z <= current.radius; z++) {
            let location = [current.origin[0]+x*16, 0, current.origin[1]+z*16];
            let status = loaded_status(location);
            if (status > 0) {
                for (const [ticket] of chunk_tickets(location)) {
                    let type = ticket.replace(/^minecraft:/, "");
                    if ((showActivity || type !== "unknown") && colors[type]) { status = type; break; }
                }
            } else {
                status = generation_status(location);
                if (status) status = status.replace(/^minecraft:/, "").replace(/^light$/, "light_gen");
            }
            let previous = current.cache.get(x + "," + z);
            if (!previous || previous.status !== status || previous.expires <= now) result.push([x,z,status]);
        }
        return result;
    });
    const shapes = [];
    for (const [x,z,status] of changes) {
        let key = x + "," + z;
        let previous = current.cache.get(key);
        if (previous && previous.status !== status) shapes.push(tile(current, user, x, z, previous.status, 0));
        shapes.push(tile(current, user, x, z, status, 150));
        current.cache.set(key, {x,z,status, expires: now+refreshInterval+Math.floor(Math.random()*40)});
    }
    if (shapes.length) in_dimension(current.plot, () => draw_shape(shapes));
    schedule(5, () => render(current));
}
