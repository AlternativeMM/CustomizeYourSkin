# Customize Your Skin · Fabric 26.3

Customize Your Skin is a client-side mod for Minecraft Java Edition 26.3. Try on 104 built-in items, import your own clothing, and preview an outfit on Steve or Alex. You can also mark hair that should stay visible over clothing and align glasses with your skin's eyes.

## Installation

1. Set up a Minecraft 26.3 profile with Fabric Loader 0.20.1 or later and Java 25.
2. Install Fabric API for Minecraft 26.3. The tested version is `0.170.0+26.3`.
3. Copy `customizeyourskin-1.1.16+26.3.jar` from `build/libs` into the profile's `mods` folder. The JAR ending in `-sources.jar` contains the source code.

## Try on an outfit

1. Click **Wardrobe** below the player model on the title screen or in the pause menu (**Esc**). You can drag the model to rotate it in either menu.
2. Click **Import PNG** or drop a 64×64 skin PNG into the wardrobe outside the **Custom** tab. Mark the hair and eyes or click **Skip**. You can also try on clothes with a default model before importing a skin.
3. Choose a category on the left. Hover over an icon to see its name. Click an item to put it on or take it off, and scroll to see more items.
4. Drag the preview to rotate your character. Use the button below the model to switch between **Steve (Wide)** and **Alex (Slim)**.

**Save writes the outfit to disk and uploads the finished skin to your Minecraft account.** You need to import a base skin before saving and sign in to Minecraft for the upload. If the upload fails, the local profile still contains your outfit. Click **Back** or press **Esc** to leave without saving outfit changes.

### Favorites and headwear

Right-click an item or click the star in the top-right corner of its card to add it to **Favorites**. Repeat either action to remove it. The star tab lists items in the order you added them and lets you combine items from different categories.

The mod writes changes to `favorites.json` immediately. **Remove all** takes off the outfit and keeps your favorites. Pressing **Esc** also keeps your favorites.

Headbands share the **Headwear** slot with hats. When you open an older profile, the mod moves the headband into that slot. If the profile had both a hat and a headband equipped, the hat takes precedence.

### How sleeves fit Alex

When you switch to Alex, the wardrobe checks the base skin and each item separately. Visible pixels in areas used only by Steve indicate a wide texture. The mod narrows both arm layers from four pixels to three while keeping the side faces at their original width.

On each remaining face, the mod keeps both edges and one of the two middle pixels. It favors marked hair and high-contrast details. Fine patterns can change slightly.

Thumbnails, the preview, and the uploaded skin all use the fitted textures. The mod keeps the original PNGs and stores masks in the original pixel coordinates. Switching back to Steve restores the originals. The mod does not widen slim sleeves.

## Hair and eye masks

The mask editor opens after you import a skin. You can reopen it with **Masks** in the wardrobe.

### Keep hair visible over clothing

On the **Hair** tab, mark the strands that should appear over clothing, such as long hair across the shoulders or back. The turquoise highlight appears only in the editor. Drag the model on the right to rotate it, then click **Try on** to see the current outfit.

| Control | Action |
| --- | --- |
| **Brush** | Mark pixels. |
| **Eraser** or right-click | Remove pixels from the selection. |
| **Fill** | Select connected pixels of exactly the same color. |
| **Pick color** | Select all matching pixels on the same layer of the same body part. |
| **Both layers** | Cycle between both layers, the inner layer, and the outer layer for viewing and editing. |
| Mouse wheel | Zoom in or out. |
| Hold the middle mouse button and drag | Pan across the texture. |
| **Ctrl+Z** / **Ctrl+Y** | Undo or redo a change. |

Marked hair appears over T-shirts, outerwear, pants, shoes, and the parts of a suit below the head. Accessories, glasses, headwear, and suit hoods on the head take precedence over hair.

### Align glasses with the eyes

1. Open **Masks** and select **Eyes**. On the enlarged 8×8 face, mark the full height of both eyes. Switch to **Outer layer** if the eyes are drawn there.
2. The preview shows glasses automatically. Click **Pair 1/4** to cycle through the built-in frames without equipping them. Use **Hide glasses** and **Try glasses** to compare the fit with the original face.
3. Click **Done** to save the masks, then equip a pair in the **Glasses** category.

The mod centers the lenses vertically between the highest and lowest marked rows. The temples and strap move with the lenses. The frame keeps its width and stays within the head texture.

The wardrobe includes four built-in pairs. Three legacy heights of the black frames share one card. Older outfits keep their saved height until you mark the eyes. Each pair appears only once in **Favorites**.

### Save or clear masks

**Done** saves both masks locally in `config/customizeyourskin/hair`. The original PNG and your Minecraft account stay unchanged. Masks follow the skin's pixel data, so renaming the file keeps the masks. Changing the pixels requires new masks.

Press **Esc** or click **Skip** to keep the previous masks. To reset just one tab, click **Clear** on that tab and then **Done**. Clearing **Eyes** restores the default glasses height and keeps the hair mask.

## Add custom clothing

1. Open **Custom** (the folder with a plus sign), click **+** in the first cell, then click **Choose PNG**. You can also drop one 64×64 PNG onto the **Custom** tab or the item form. Dropping a file on another wardrobe tab replaces the base skin.
2. Name the item and choose one of the eight category icons. The category determines the equipment slot and drawing order. Equipping a jacket replaces the current jacket. Custom clothing respects hair masks, and custom glasses use the marked eye height.
3. Choose the source model using the table below.
4. For a standalone clothing texture, keep the background transparent. For a full skin, click **Select clothing**, mark the pixels you want on both layers, and check the result with **Try on**. Click **Done** to use only the selected pixels. You can revise the selection before saving. Without a selection, the entire PNG becomes the item.
5. Rotate the preview to check the fit, then click **Add item**. This saves the item locally. Equip it from **Custom** or its regular category. **Save** in the main wardrobe uploads the finished skin to your account.

| Source model | When to use it |
| --- | --- |
| **Auto (both models)** | The default for most textures. The mod checks whether the sleeves need narrowing. |
| **Steve (Wide)** | Use this if auto-detection misses wide sleeves, for example when the backs are transparent. The item stays equipped on Alex with fitted sleeves. |
| **Alex (Slim)** | Use this for sleeves already drawn for Alex. The mod skips conversion and removes the item when you switch to Steve. |

Click the turquoise pencil on a custom item to edit its name, category, model, or texture. Favorites work the same way as for built-in items. Confirming **Delete** moves the item's folder to `custom/.trash`, unequips the item, and removes it from Favorites. The original PNG outside the library stays in place.

### Manage the library on disk

Click **Folder** in **Custom** to open the library. Each item lives in `config/customizeyourskin/custom/<id>/` and contains two files.

| File | Contents |
| --- | --- |
| `texture.png` | A 64×64 copy of the clothing texture. |
| `item.json` | The item's name, category, and source model. |

Here is a sample `item.json` for a mint sweater.

```json
{
  "name": "Mint sweater",
  "category": "OUTERWEAR",
  "model": "BOTH"
}
```

To add an item manually, create a unique folder with a name of 1–80 lowercase English letters, digits, hyphens, or underscores. The folder name is the permanent ID used by outfits and favorites.

- Valid categories are `PANTS`, `SHOES`, `SHIRTS`, `OUTERWEAR`, `ACCESSORIES`, `GLASSES`, `HATS`, and `SUITS`.
- Valid models are `BOTH`, `WIDE`, and `SLIM`.

Click **Reload** after changing files outside the game. The mod skips unreadable item folders and logs the reason. Minecraft generates 3D thumbnails automatically for new and existing items using both texture layers and the selected arm width.

### Move your wardrobe to another game directory

Copy `profile.json` and `base_skin.png` from `config/customizeyourskin` to the same location in the new game directory. Include `favorites.json` and the `hair` and `custom` folders if present. The development client uses the `run` directory.

## Development

The project uses the [official Fabric example mod for 26.3](https://github.com/FabricMC/fabric-example-mod/tree/26.3) and Mojang's class names without Yarn mappings. Dependency versions are in [gradle.properties](gradle.properties).

### Build and run

Use JDK 25. In IntelliJ IDEA, set the Gradle JVM to JDK 25.

On Windows, [gradle-local.bat](gradle-local.bat) uses the JDK in `.dev/jdk` when available. Otherwise, the Gradle Wrapper uses Java from your environment.

```powershell
.\gradle-local.bat clean build
.\gradle-local.bat runClient
```

On macOS and Linux, run the Gradle Wrapper directly.

```sh
./gradlew clean build
./gradlew runClient
```

### Add a built-in item

Place a 64×64 PNG in [textures/accessories](src/main/resources/assets/customizeyourskin/textures/accessories). Add an entry to the matching category array in [wardrobe.json](src/main/resources/assets/customizeyourskin/wardrobe.json).

```json
{"id": "shirt5", "layer": "tshirt_5.png"}
```

Keep existing IDs stable so older profiles still load. The item `shoes12` uses `shoes_13.png` because the original project lacked `shoes_12.png`.

### Replace category icons

The ten pixel icons are in [textures/categories](src/main/resources/assets/customizeyourskin/textures/categories). Save each replacement as a 16×16 PNG with a white silhouette on a transparent background, keeping the original filename. The interface tints the icon on hover and when selected.

### How clothing layers work

The head, torso, arms, and legs each have an inner and an outer surface. When an upper garment covers an inner pixel with an alpha value of 254 or 255, the mod clears the corresponding outer pixel from the previous layer in a working copy. It then draws the upper garment's own details. This keeps a T-shirt visible through a jacket's neckline while hiding it under the fabric. Removing the jacket restores the underlying layers from their original textures.

- `Wardrobe.java` tracks equipped items. Its `Category` enum sets the drawing order, with suits drawn last.
- `SkinLayout.java` defines the texture coordinates shared by the mask editor, preview, and saved skin for both arm widths.
- `SkinImages.java` handles transparency and applies the hair mask rules described above.
- `SkinTexture.java` manages client textures. `SkinProfileManager.java` and `SkinUploader.java` handle local storage and uploads separately from the editor screen.

### Run checks

The build runs `verifyWardrobe` to check item IDs and images. To run the in-game smoke test on Windows, use the following command.

```powershell
.\gradle-local.bat runClient -I src/smoke/launch.gradle --no-configuration-cache
```

The test launches Minecraft, checks every cross-category item pair pixel by pixel on Steve and Alex, and verifies profile handling. It creates a separate world in `run/saves`, checks the pause menu, player model, and skin override, saves screenshots to `run/screenshots`, and closes the game. It does not upload a skin. Look for log lines beginning with `CYS PASS`.

To run an automated fitting session instead, set `CYS_FITTING` to the full path of a skin PNG before running the same command. The client saves one screenshot per item in `run/fitting-*/screenshots`. Set `CYS_HATS_ONLY` to limit the session to headwear. Unset both variables to return to the regular smoke test.

For a release, run a clean build without the smoke test script.

### Project history

[ANALYSIS-26.3.md](ANALYSIS-26.3.md) covers the original 1.21.x project. [wardrobe-audit.json](wardrobe-audit.json) belongs to that analysis. The game loads the catalog from the bundled `wardrobe.json`.
