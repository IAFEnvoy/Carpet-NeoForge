const geometry = require("shapes");

function __config() {
    const commands = {};
    for (const [shape, action] of Object.entries({
        "sphere <center> <radius> <block>": sphere,
        "ball <center> <radius> <block>": ball,
        "diamond <center> <radius> <block>": filledDiamond,
        "diamond <center> <radius> <block> hollow": hollowDiamond,
        "pyramid <center> <radius> <height> <pointing> <orientation> <block> <hollow>": pyramid,
        "cone <center> <radius> <height> <pointing> <orientation> <block> <hollow>": cone,
        "cuboid <center> <radius> <height> <orientation> <block> <hollow>": cuboid,
        "cylinder <center> <radius> <height> <orientation> <block> <hollow>": cylinder
    })) {
        commands[shape] = [action, null];
        commands[shape + " replace <replacement>"] = action;
    }
    return {scope: "global", commands, arguments: {
        center: {type: "pos", loaded: true}, radius: {type: "int", min: 0, max: 32},
        height: {type: "int", min: 1, max: 128}, replacement: {type: "blockpredicate"},
        orientation: {type: "term", options: ["x", "y", "z"]},
        pointing: {type: "term", options: ["up", "down"]},
        hollow: {type: "term", options: ["hollow", "solid"]}
    }};
}

function applyBlocks(positions, block, predicate) {
    const [name, tag, properties, nbt] = predicate || [];
    let changed = 0;
    for (const pos of positions) {
        let existing = mc.world.block(pos);
        if (name != null && String(name) !== String(existing)) continue;
        if (tag != null && !mc.world.block_tags(existing, tag)) continue;
        if (properties && Object.keys(properties).some(key => mc.world.block_state(existing, key) !== properties[key])) continue;
        if (nbt != null && !tag_matches(mc.world.block_data(existing), nbt)) continue;
        if (mc.world.set(pos, block)) changed++;
    }
    console.log("Filled " + changed + " blocks");
    return changed;
}

function sphere(pos, r, block, predicate) { return applyBlocks(geometry.draw_sphere(pos, r, true), block, predicate); }
function ball(pos, r, block, predicate) { return applyBlocks(geometry.draw_sphere(pos, r, false), block, predicate); }
function filledDiamond(pos, r, block, predicate) { return applyBlocks(geometry.draw_filled_diamond(pos, r), block, predicate); }
function hollowDiamond(pos, r, block, predicate) { return applyBlocks(geometry.draw_diamond(pos, r), block, predicate); }
function pyramid(pos, r, h, direction, axis, block, hollow, predicate) {
    return applyBlocks(geometry.draw_pyramid(pos, r, h, direction, axis, hollow, true), block, predicate);
}
function cone(pos, r, h, direction, axis, block, hollow, predicate) {
    return applyBlocks(geometry.draw_pyramid(pos, r, h, direction, axis, hollow, false), block, predicate);
}
function cuboid(pos, r, h, axis, block, hollow, predicate) {
    return applyBlocks(geometry.draw_prism(pos, r, h, axis, hollow, true), block, predicate);
}
function cylinder(pos, r, h, axis, block, hollow, predicate) {
    return applyBlocks(geometry.draw_prism(pos, r, h, axis, hollow, false), block, predicate);
}
