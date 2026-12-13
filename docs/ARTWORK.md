# Cliperoo artwork

The Plastic and Wooden Clipper sprites come from the supplied `CliperooAssets.zip`. Each material has happy, restless, frustrated and exhausted expressions. All eight sprites share one crop on their original 1728 × 2304 canvas so the expressions stay aligned when they change. Android ships 288 × 384 transparent WebP versions in `drawable-nodpi`. Together they occupy 201,242 bytes. Keep the source ZIP and layout references outside the app resources.

Tap Clipper on My Paper to switch materials. Plastic is the default. The selection is stored on the device and applies to the Paper editor, the color preview and the next Living Clipper appearance. The mood comes from the existing wellbeing state. New snapshots freeze the owner’s material and mood for the preview and Archive. Older snapshots use the compatible fallback for the fields they contain.

Keep the Paper itself as a Compose surface and Archive folders as an interactive, searchable list. The supplied layout sketches serve as references for placement and spacing.
