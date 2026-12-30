// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

// The shipped controller keys also identify particle and motion programs. The workbench promotes designs in place.
const editions = new Map([
    ['steam-fluid-drill-dev', 'steam-fluid-drill-new-r2'],
    ['crust-matter-aggregator-dev', 'crust-matter-aggregator-new-r2'],
    ['vein-steam-pyrolyzer-dev10', 'vein-steam-pyrolyzer-new'],
    ['atmospheric-centrifuge-dev', 'atmospheric-centrifuge-new-r2'],
    ['large-solar-overpressure-array-dev', 'large-solar-overpressure-array-new-r2'],
    ['thermo-chemical-dense-steam-generator-dev', 'thermo-chemical-dense-steam-generator-new-r2'],
    ['kinetic-processing-array-dev', 'kinetic-processing-array-new-r2'],
    ['siemens-martin-furnace-dev', 'siemens-martin-furnace-new-r2'],
    ['dense-state-manipulator-dev', 'dense-state-manipulator-new-r2'],
    ['steam-singularity-entangler-dev', 'steam-singularity-entangler-new'],
    ['spacetime-calibration-dev11', 'spacetime-calibration-new'],
    ['spacetime-altar-dev2', 'spacetime-altar-new'],
]);

export function reviewedEdition(controllerKey) {
    return editions.get(controllerKey) ?? controllerKey;
}
