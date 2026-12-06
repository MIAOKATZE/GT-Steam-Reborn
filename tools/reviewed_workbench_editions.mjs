// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

// The shipped controller keys also identify particle and motion programs. The workbench promotes designs in place.
const editions = new Map([
    ['steam-fluid-drill-dev', 'steam-fluid-drill-new-r2'],
    ['atmospheric-centrifuge-dev', 'atmospheric-centrifuge-new-r2'],
    ['dense-state-manipulator-dev', 'dense-state-manipulator-new-r2'],
    ['thermo-chemical-dense-steam-generator-dev', 'thermo-chemical-dense-steam-generator-new-r2'],
]);

export function reviewedEdition(controllerKey) {
    return editions.get(controllerKey) ?? controllerKey;
}
