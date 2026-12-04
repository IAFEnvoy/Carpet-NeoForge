function _euclidean_sq(a, b) {
    return a.reduce((sum, coordinate, i) => sum + (coordinate - b[i]) ** 2, 0);
}

function _euclidean(a, b) {
    return Math.sqrt(_euclidean_sq(a, b));
}

function _manhattan(a, b) {
    return a.reduce((sum, coordinate, i) => sum + Math.abs(coordinate - b[i]), 0);
}

function _vec_length(a) {
    return Math.sqrt(a.reduce((sum, coordinate) => sum + coordinate ** 2, 0));
}

function _round(number, precision) {
    return Math.round(number / precision) * precision;
}

module.exports = { _euclidean_sq, _euclidean, _manhattan, _vec_length, _round };
