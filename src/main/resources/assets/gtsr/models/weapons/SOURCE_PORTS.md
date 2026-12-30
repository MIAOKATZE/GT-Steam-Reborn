# GT-Outpost portable weapon adaptations

Source project: GT-Outpost by MiaoKatze, https://github.com/MIAOKATZE/GT-Outpost.
Local source used: E:/CodeGT/GT-Outpost.

The adapted Java effects in com.miaokatze.gtsr.client.weapons.outpost retain
their original attribution. MIAOKATZE licenses this version under the root LICENSE.
SOURCE_LICENSE.txt records the historical AGPL-3.0-or-later grant. The author-owned weapon artwork is designated CC BY-NC-ND 4.0 from GTSR v2.1.37;
see SOURCE_ASSET_LICENSE.txt and the root NOTICE.md. Valid historical grants remain effective.

Direct source implementations used include OverrideHudRenderer.drawArcBand,
GatlingClientFxManager/MotorLoopSound, GatlingFxProfile, FxEntityWorldPass,
EntityMuzzleFlash, SmokePuffEntity, EntityVisualCasing/RenderVisualCasing,
ProjectileTrailFx, ExplosionEffectFactory and CurvedAimTrajectoryRenderer.
QLZ04 uses the round26 CombatEffectsClient/WeaponFxProfiles explosive impact
branch and its SupportBlastMesh, PixelBlastMesh and BlastFxGeometry renderers,
with actual blast radius 2.0. T20 uses only SMALL flash and smoke visuals.
Portable adaptations change resource names, player attachment, budgets and
muzzle flash size; they do not require GT-Outpost at runtime.

Earlier portable LM12, T20 and QLZ04 artwork came from GT-Outpost, including
heat meshes derived from those barrels. The current five assembled weapon
models, their UV atlases, three matching heat meshes and five inventory icons
are original GT-Steam-Reborn artwork, designated CC BY-NC-ND 4.0. They retain
the GTSR mounting points and weapon identities. GTMD informed the framing and
finish, with no imported geometry, textures or animation data. The projectile
and casing artwork and textures/weapons/turret_heat_ramp.png retain their
GT-Outpost attribution. The ramp is copied byte for byte from GT-Outpost
textures/fx/turret_heat_ramp.png. The heat rendering follows
TurretObjRenderer.renderRedHotPass and GatlingFxProfile heat colors.

The original GTSR QLZ04 model has a split receiver. The eight-position drum
turns inside the opening between the front tube and the rear housing. Its top
marker shares the GTSR muzzle axis at every indexed stop. The axle carrier
and the alternative box feed use the same two seating planes and side access.
These meshes and their animation pivots are authored in local model space.

## Current weapon recordings

Since v2.2.75, the LM12, T20 and QLZ04 firing sounds and the LM12 motor
use edited GT-Monolithic-Dominion recordings. The same library supplies
the mechanical actions, shell impacts and flyby. Project 1017 and Project
1225 use original Sound (AudioGen) recordings edited for GTSR. The overheat
cue combines a GTMD motor stop with a Sound steam layer. The source revision,
recording names and CC0 credits are in [sound credits](../../sounds/CREDITS.txt).

## Earlier GT-Outpost sound adaptations

Earlier releases used GT-Outpost sounds, including gatling_motor.ogg.
Source paths and checksums for those versions were recorded in the project's
plan/implementation/weapons-v1.20.89 evidence.

The former Project 107 used GT-Outpost's assets/gto/sounds/coilgun_charge.ogg
for unstable charging. Both fire modes used the 2A3 cannon recording
assets/gto/sounds/gun_2a3_fire.ogg. The original event was mapped in
com/miaokatze/gto/terminal/CombatSoundEvents.java and registered in
assets/gto/sounds.json as gto:gun_2a3_fire. GTSR retains the filenames
coilgun_charge.ogg and heavy_cannon_fire.ogg for its current recordings.
