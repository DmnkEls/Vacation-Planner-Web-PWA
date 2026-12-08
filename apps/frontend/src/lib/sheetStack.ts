// Offene Dialoge in der Reihenfolge des Öffnens: Escape und Tab gelten nur für den obersten.
const open: symbol[] = [];

export const pushSheet = (id: symbol) => void open.push(id);
export const popSheet = (id: symbol) => void open.splice(0, open.length, ...open.filter((x) => x !== id));
export const isTopSheet = (id: symbol) => open[open.length - 1] === id;
