function __config() {
    return {stay_loaded: false, commands: {"shapes <duration>": "test_shapes"},
        arguments: {duration: {type: "int", min: 0, max: 1000, suggest: [100]}}};
}

function test_shapes(duration) {
    const user = player();
    if (!user) return 0;
    const origin = pos(user);
    const far = origin.map(n => n+10);
    const [x,y,z] = origin;
    mc.world.set(origin, "glass");
    mc.world.set(far, "glass");
    mc.server.schedule(duration, () => {
        mc.world.set(origin, "air");
        mc.world.set(far, "air");
    });

    const shapes = [];
    for (let i = 0; i < 10; i++) {
        shapes.push(["line", duration, {from: origin, to: [x-i,y+10,z+10], color: 0xff0000ff}]);
        shapes.push(["line", duration, {from: origin, to: [x-10,y+i,z+10], color: 0x00ff00ff}]);
        shapes.push(["line", duration, {from: origin, to: [x-10,y+10,z+i], color: 0x0000ffff}]);
    }
    for (let i = 0; i < 20; i++) {
        let square = i*i/10;
        shapes.push(["box", duration, {from: [x+i,y+square,z], to: [x+i+2,y+square+2,z+2], color: 0xff0000ff, fill: 0xff000030}]);
        shapes.push(["box", duration, {from: [x,y+i,z+square], to: [x+2,y+i+2,z+square+2], color: 0x00ff00ff, fill: 0x00ff0030}]);
        shapes.push(["box", duration, {from: [x,y+square,z+i], to: [x+2,y+square+2,z+i+2], color: 0x0000ffff, fill: 0x0000ff30}]);
    }
    mc.server.draw_shape(shapes);
    return 1;
}
