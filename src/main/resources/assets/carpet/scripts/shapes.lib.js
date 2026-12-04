function draw_sphere(center, radius, hollow = true) {
    if (radius === undefined) return draw_sphere(center[0], center[1], center[2]);
    return solid(center, radius, (x, y, z) => x*x + y*y + z*z <= radius*radius, hollow);
}

function draw_diamond(center, radius) {
    if (radius === undefined) return draw_diamond(center[0], center[1]);
    return solid(center, radius, (x, y, z) => Math.abs(x) + Math.abs(y) + Math.abs(z) <= radius, true);
}

function draw_filled_diamond(center, radius) {
    if (radius === undefined) return draw_filled_diamond(center[0], center[1]);
    return solid(center, radius, (x, y, z) => Math.abs(x) + Math.abs(y) + Math.abs(z) <= radius, false);
}

function solid(center, radius, contains, hollow) {
    const points = [];
    for (let y = -radius; y <= radius; y++) {
        for (let x = -radius; x <= radius; x++) {
            for (let z = -radius; z <= radius; z++) {
                if (contains(x, y, z) && (!hollow || !contains(x+1,y,z) || !contains(x-1,y,z) ||
                    !contains(x,y+1,z) || !contains(x,y-1,z) || !contains(x,y,z+1) || !contains(x,y,z-1))) {
                    points.push([center[0]+x, center[1]+y, center[2]+z]);
                }
            }
        }
    }
    return points;
}

function planePoint(center, offset, axis, u, v) {
    const point = center.slice();
    point[axis] += offset;
    point[(axis+1)%3] += u;
    point[(axis+2)%3] += v;
    return point;
}

function fill_flat_rectangle(center, offset, radius, orientation, hollow) {
    const axis = {x: 0, y: 1, z: 2}[orientation];
    if (axis === undefined) throw new Error("Orientation must be x, y or z");
    const points = [], size = Math.floor(radius);
    for (let u = -size; u <= size; u++) for (let v = -size; v <= size; v++) {
        if (!hollow || Math.abs(u) === size || Math.abs(v) === size) points.push(planePoint(center, offset, axis, u, v));
    }
    return points;
}

function fill_flat_circle_points(center, orientation, offset, hollow, a, b) {
    const axis = {x: 0, y: 1, z: 2}[orientation];
    if (axis === undefined) throw new Error("Orientation must be x, y or z");
    const points = new Map();
    function add(u, v) { points.set(u + "," + v, planePoint(center, offset, axis, u, v)); }
    for (const sign of [-1,1]) {
        if (hollow) {
            for (const side of [-1,1]) {
                add(sign*a, side*b);
                add(sign*b, side*a);
            }
        } else {
            for (let v = -a; v <= a; v++) add(v, sign*b);
            for (let v = -b; v <= b; v++) add(sign*a, v);
        }
    }
    return Array.from(points.values());
}

function fill_flat_circle(center, offset, radius, orientation, hollow) {
    let a = 0, b = Math.floor(radius), error = 3-2*b;
    const points = new Map();
    while (a <= b) {
        for (const point of fill_flat_circle_points(center, orientation, offset, hollow, a, b)) {
            points.set(point.join(","), point);
        }
        if (error <= 0) error += 4*a+6;
        else { error += 4*(a-b)+10; b--; }
        a++;
    }
    return Array.from(points.values());
}

function fill_flat(center, offset, radius, square, orientation, hollow) {
    const fill = square ? fill_flat_rectangle : fill_flat_circle;
    return fill(center, offset, radius, orientation, hollow);
}

function draw_pyramid(center, radius, height, pointing, axis, hollow, square) {
    if (radius === undefined) return draw_pyramid.apply(null, center);
    const points = [], up = pointing === "up";
    for (let layer = 0; layer < height; layer++) {
        let size = up ? radius*(1-layer/height)-1 : radius*layer/height;
        let open = hollow === "hollow" && layer !== (up ? 0 : height-1);
        for (const point of fill_flat(center, layer, size, square, axis, open)) points.push(point);
    }
    return points;
}

function draw_prism(center, radius, height, axis, hollow, square) {
    if (radius === undefined) return draw_prism.apply(null, center);
    const points = [];
    for (let layer = 0; layer < height; layer++) {
        let open = hollow === "hollow" && layer > 0 && layer < height-1;
        for (const point of fill_flat(center, layer, radius+.5, square, axis, open)) points.push(point);
    }
    return points;
}

module.exports = {draw_sphere, draw_diamond, draw_filled_diamond, draw_pyramid, draw_prism,
    fill_flat, fill_flat_circle, fill_flat_circle_points, fill_flat_rectangle};
