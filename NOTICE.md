# MIAOKATZE Projects: License Scope, Attribution, and Legal Compliance

## Project identification and material scope

- Original project: **GT-Steam-Reborn** (`gtsr`).
- Author/publisher: **MIAOKATZE**, subject to the actual authorship and upstream records.
- Canonical source: https://github.com/MIAOKATZE/GT-Steam-Reborn
- The independent asset terms apply from **v2.1.37**. No earlier effective grant is withdrawn.
- The default code license returns to AGPL-3.0-only with the project’s additional terms in v2.3.11. For v2.3.10, see the BSD-3-Clause + Additional Terms shipped with that version.
- Exact resource designations: [legal/asset-scope.json](legal/asset-scope.json). Later matching rules override earlier rules.
- Code and otherwise undesignated functional project material: AGPL-3.0-only; code additionally points to AGPL-ADDITIONAL-TERMS.md. Standard licenses and third-party notices retain their own terms.

| Resource path | License | Scope / notice |
| --- | --- | --- |
| `assets/gtsr/textures/**/*.png` | CC-BY-NC-ND-4.0 | independent project artwork |
| `assets/gtsr/sounds/**/*.ogg` | CC-BY-NC-ND-4.0 | project sound-effect and music production |
| `assets/gtsr/models/weapons/*.obj` | CC-BY-NC-ND-4.0 | original GTSR weapon bodies and heat meshes, plus GT-Outpost projectile and casing artwork |
| `assets/gtsr/models/weapons/*.weaponmesh` | CC-BY-NC-ND-4.0 | compiled representation of the same weapon artwork |
| `assets/gtsr/liminal/**/*.obj` | CC-BY-NC-ND-4.0 | creature and encounter artwork |
| `assets/gtsr/liminal/**/*.mtl` | CC-BY-NC-ND-4.0 | artistic model material definitions |
| `assets/gtsr/liminal/**/*.png` | CC-BY-NC-ND-4.0 | creature and encounter artwork |
| `assets/gtsr/liminal/**/*.rigmesh` | CC-BY-NC-ND-4.0 | compiled representation of creature artwork |
| `assets/gtsr/critical/models/*.geometry.json` | CC-BY-NC-ND-4.0 | machine model artwork |
| `assets/gtsr/critical/models/*.gcjb` | CC-BY-NC-ND-4.0 | compiled representation of machine artwork |
| `assets/gtsr/remaster/prefabs/**/*.json.gz` | CC-BY-NC-ND-4.0 | independent prefab artistic layout |
| `assets/gtsr/remaster/prefabs/**/*.gcjb` | CC-BY-NC-ND-4.0 | compiled representation of prefab artistic layout |
| `assets/gtsr/workeffects/*.png` | CC-BY-NC-ND-4.0 | independent effect artwork |
| `assets/gtsr/liminal/**/models/rig_animation.json` | CC-BY-NC-ND-4.0 | independent authored creature animation data |
| `assets/gtsr/machinevisual/motions.json` | CC-BY-NC-ND-4.0 | independent authored machine animation motion data |
| `assets/gtsr/structures/**/*.json` | CC-BY-NC-ND-4.0 | independent artistic structure layout; unprotectable facts and program logic are excluded |
| `assets/gtsr/machinevisual/reviewed/rotor-*.bin.gz` | CC-BY-NC-ND-4.0 | original artistic rotor geometry only |
| `assets/gtsr/structures/reviewed/*.json.gz` | CC-BY-NC-ND-4.0 | original artistic layout only |

The rotor and compressed structure designations cover only original artistic contributions in distributions carrying this notice. Functional data, block IDs and upstream textures remain outside this grant. The source archive uses the same model paths as the runtime JAR relative to the model root. See assets/gtsr/models/weapons/SOURCE_PORTS.md for GT-Outpost credits, including the retained heat ramp.

GT-Outpost weapon models are the same author's assets. Their designation in this version is CC BY-NC-ND 4.0; historical effective grants are not withdrawn.

CC0 source recordings identified in assets/gtsr/sounds/CREDITS.txt remain CC0. The NC-ND designation covers only copyrightable project-authored recordings, arrangements, and creative layers, and cannot restrict those underlying CC0 inputs.

The NC-ND designation covers protectable artistic expression, not program code, functional configuration, block identifiers, unprotectable facts, or an independent replacement implementation.

The adapted Java effect code in `src/main/java/com/miaokatze/gtsr/client/weapons/outpost/` retains its recorded AGPL-3.0-or-later grant; this code exception does not change the CC BY-NC-ND designation of independent weapon artwork.

## 1. Licensing Structure

1. Project code that the rights holders are authorized to license under this scheme is licensed under the GNU Affero General Public License, version 3 (AGPL-3.0-only), with the reasonable additional terms in AGPL-ADDITIONAL-TERMS.md. Preserve the standard AGPLv3 text unchanged.
2. Independent artwork, models, animation, artistic interface elements, icons, sound effects, and music expressly designated as covered assets are licensed under CC BY-NC-ND 4.0. See the [asset notice](legal/asset-notice.md) and [CC legal code](LICENSE-CC-BY-NC-ND.txt).
3. Third-party material remains under its applicable licenses. This scheme does not relicense another rights holder's material or change the licenses of external dependencies or Minecraft.
4. Material not expressly included in a new grant, and previous versions, retain their effective existing permissions. A suffix, directory location, or Git author name does not by itself establish ownership.

These licenses are not alternative choices for the same material and do not substitute for each other. AGPL-covered code may be commercially used under its terms; a use involving NC assets must separately satisfy the applicable asset permissions.

An original-project source link serves attribution and is distinct from a distributor's obligation to provide Corresponding Source. When choosing a network address as the source-delivery method, ensure that the relevant recipients can obtain the corresponding version as required by AGPLv3. An expired link or private repository inaccessible to those recipients is not a substitute. This notice neither mandates a hosting platform nor excludes other source-delivery methods permitted by AGPLv3.

## 2. Authorship and Provenance Records

MIAOKATZE is the author/publisher identification used for this project family. The actual copyright holders of particular material are determined by its genuine copyright and provenance records.

Use the original project name and canonical source address for this distribution, and retain applicable records of other authors, upstream projects, and asset sources.

An adopted project's records must identify at least its original project name, canonical source address, actual author attributions, directories or files designated as independent assets, and third-party or other licensing exceptions. Directory-level scope with specified exceptions is permitted; an individual license file for every image is not required.

Preserve genuine upstream provenance. Identify modifications reasonably, do not misrepresent an unofficial version as an official MIAOKATZE release, and do not imply endorsement that has not been given.

## 3. Independent Legal and Operational Compliance

This section and section 6 of AGPL-ADDITIONAL-TERMS.md are declaratory notices about legal obligations, not additional conditions of AGPLv3 or the CC license. They create no author-approval procedure, submission of business credentials or tax documents to the author, use blacklist, or new automatic license-termination event.

The copyright license does not exempt persons from law applicable to their identity, territory, users, and actual activities. Operators commercially distributing or operating the project, or modpacks, maps, servers, and services containing its material, remain responsible for legally applicable obligations, including:

- tax reporting, payment, invoicing, accounting, and registration where required;
- business qualifications, licenses, permits, approvals, and filings legally required for the activity;
- consumer rights, pricing and advertising requirements, and protection of personal information;
- protection of minors, including legally required identity verification, anti-addiction measures, permitted service times, and spending protections.

The project author supplies no operator qualifications, approvals, guarantees, or endorsement. Whether a particular permit, registration, filing, or minors-protection measure is required depends on applicable law and the actual activity. This notice does not declare that every server needs one particular permit or that every instance of access by a minor is unlawful.

Fees, sponsorship, or donations do not by themselves establish an AGPLv3 violation. Copyright-license compliance, asset permissions, platform terms, and statutory business compliance are assessed separately. An open-source copyright permission must not be represented as another rights holder's authorization or a legal qualification to operate.

Labels such as "malicious porting" do not independently terminate a license. Removal of required attribution, misrepresentation of origin, false claims of official status, failure to provide required source, and other conduct are assessed according to their actual facts and the applicable license or law. Statutory liability is addressed under applicable law and competent authorities; license termination and reinstatement remain governed by the applicable license.

This section does not excuse a use of independently licensed assets that requires separate permission.

## 4. Scope, Existing Grants, and Adoption

This scheme applies only to new grants that authorized rights holders expressly adopt. It does not retroactively revoke effective previous permissions, override rights in third-party fonts, audio, models, or other material.

When maintaining a distribution, reconcile the repository and JAR license files, provenance records, and asset scope. Preserve genuine third-party notices and keep source and binary scope declarations consistent.

If an explanatory statement here is inconsistent with the applicable standard AGPLv3 or CC legal code, apply the standard license text. This notice must not be used to impose additional restrictions that the relevant standard license does not permit.
