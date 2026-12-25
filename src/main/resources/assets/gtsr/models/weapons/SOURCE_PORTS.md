# GT-Outpost portable weapon adaptations

Source project: GT-Outpost by MiaoKatze, https://github.com/MIAOKATZE/GT-Outpost.
Local source used: E:/CodeGT/GT-Outpost.

The adapted Java effects in com.miaokatze.gtsr.client.weapons.outpost retain
their original attribution and use the project's AGPL-3.0-or-later license.
The full license is included in SOURCE_LICENSE.txt. The author-owned weapon artwork is designated CC BY-NC-ND 4.0 from GTSR v2.1.37;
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

Weapon sound assets, including gatling_motor.ogg, originate from GT-Outpost.
Detailed source paths, adaptation boundaries and checksums are recorded in
the project's plan/implementation/weapons-v1.20.89 evidence.

107 unstable charging uses GT-Outpost assets/gto/sounds/coilgun_charge.ogg, copied unchanged
to assets/gtsr/sounds/weapons/coilgun_charge.ogg. Its single managed loop follows
CoilgunChargeSound progress pitch .70..1.45 and volume 0.10..0.85, with range 32.
Portable input release, held-slot changes and world changes stop the loop immediately.

107 standard and unstable firing use GT-Outpost's 2A3 heavy cannon event
`gto:gun_2a3_fire`, from `assets/gto/sounds/gun_2a3_fire.ogg`, copied unchanged
to `assets/gtsr/sounds/weapons/heavy_cannon_fire.ogg` and registered as
`gtsr:weapons.heavy_cannon_fire`. The original event belongs to the 2A3 cannon;
the portable cannon uses the asset in both modes without a GT-Outpost runtime dependency.
The original mapping is `com/miaokatze/gto/terminal/CombatSoundEvents.java`
and its registration is `assets/gto/sounds.json` (`gun_2a3_fire`).
