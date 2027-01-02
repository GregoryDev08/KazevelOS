import os
import math
import numpy as np
from PIL import Image, ImageEnhance, ImageFilter, ImageDraw, ImageChops

ART_DIR = r"C:\Users\gtipa\.gemini\antigravity\brain\17f65eed-f20b-4128-ac3c-a2d45ea3f813"
OS_THEMES = r"c:\Users\gtipa\Documents\CarLauncher\KazevelOS\assets\themes"
OS_NODPI = r"c:\Users\gtipa\Documents\CarLauncher\KazevelOS\res\drawable-nodpi"
WEB_IMAGES = r"c:\Users\gtipa\Documents\CarLauncher\kazevel-web\public\images"

os.makedirs(OS_THEMES, exist_ok=True)
os.makedirs(WEB_IMAGES, exist_ok=True)

def find_art(prefix):
    for f in sorted(os.listdir(ART_DIR)):
        if f.startswith(prefix + "_") and f.endswith(".jpg"):
            return os.path.join(ART_DIR, f)
    return None

def fit_16_9(img, w=1280, h=720):
    img = img.convert("RGB")
    iw, ih = img.size
    target = w / float(h)
    cur = iw / float(ih)
    if cur > target:
        nw = int(ih * target)
        left = (iw - nw) // 2
        img = img.crop((left, 0, left + nw, ih))
    elif cur < target:
        nh = int(iw / target)
        top = (ih - nh) // 2
        img = img.crop((0, top, iw, top + nh))
    return img.resize((w, h), Image.Resampling.LANCZOS)

def save_webp(img, path, quality=84):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "WEBP", quality=quality, method=6)
    return os.path.getsize(path)

def make_seamless_tile(img, size=512):
    """Creates a seamless edge-to-edge tileable texture using half-shift cosine cross-fade."""
    src = img.convert("RGB").resize((size, size), Image.Resampling.LANCZOS)
    arr = np.asarray(src, dtype=np.float32)
    shifted = np.roll(np.roll(arr, size // 2, axis=0), size // 2, axis=1)
    y = np.linspace(-1, 1, size)
    x = np.linspace(-1, 1, size)
    gx, gy = np.meshgrid(x, y)
    # Soft diamond/radial weight favoring center of shifted image over edges
    d = np.maximum(np.abs(gx), np.abs(gy))
    w = np.clip((d - 0.55) / 0.45, 0.0, 1.0)
    w = 0.5 - 0.5 * np.cos(w * math.pi)
    w3 = w[:, :, None]
    out = arr * (1.0 - w3) + shifted * w3
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")

def tint_grade(img, rgb_mult=(1.0, 1.0, 1.0), brightness=1.0, contrast=1.0, saturation=1.0, add_rgb=(0, 0, 0)):
    im = img.convert("RGB")
    if saturation != 1.0:
        im = ImageEnhance.Color(im).enhance(saturation)
    if contrast != 1.0:
        im = ImageEnhance.Contrast(im).enhance(contrast)
    if brightness != 1.0:
        im = ImageEnhance.Brightness(im).enhance(brightness)
    arr = np.asarray(im, dtype=np.float32)
    arr[:, :, 0] = arr[:, :, 0] * rgb_mult[0] + add_rgb[0]
    arr[:, :, 1] = arr[:, :, 1] * rgb_mult[1] + add_rgb[1]
    arr[:, :, 2] = arr[:, :, 2] * rgb_mult[2] + add_rgb[2]
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGB")

def circular_alpha_from_black(img, size=512, threshold=22, radius_frac=0.455):
    """Extracts crisp circular hardware alpha from pure black studio background."""
    src = img.convert("RGB").resize((size, size), Image.Resampling.LANCZOS)
    arr = np.asarray(src, dtype=np.uint8)
    lum = arr[:, :, 0].astype(np.float32) * 0.299 + arr[:, :, 1].astype(np.float32) * 0.587 + arr[:, :, 2].astype(np.float32) * 0.114
    yy, xx = np.mgrid[0:size, 0:size]
    cx, cy = size * 0.5, size * 0.5
    dist = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    r = size * radius_frac
    # Smooth circular edge + suppress pure-black exterior
    circle_alpha = np.clip((r - dist) / 3.0 + 0.5, 0.0, 1.0)
    black_cut = np.where((dist > r * 0.90) & (lum < threshold), np.clip((lum - 4.0) / threshold, 0.0, 1.0), 1.0)
    alpha = (np.minimum(circle_alpha, black_cut) * 255.0).astype(np.uint8)
    rgba = np.dstack([arr, alpha])
    return Image.fromarray(rgba, "RGBA")

def make_phone_frame(w=540, h=1080, light=False):
    """Generates a refined titanium smartphone frame with Dynamic Island and transparent inner screen."""
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    outer_r = 68
    bezel = 18
    inner_r = 52
    # Outer metallic rim
    rim_col = (205, 213, 222, 255) if light else (72, 82, 96, 255)
    body_col = (228, 233, 240, 255) if light else (17, 22, 32, 255)
    edge_hi = (255, 255, 255, 220) if light else (148, 163, 184, 120)
    # Side buttons
    d.rounded_rectangle([0, 220, 6, 285], radius=3, fill=rim_col)
    d.rounded_rectangle([0, 315, 6, 415], radius=3, fill=rim_col)
    d.rounded_rectangle([w - 6, 270, w, 390], radius=3, fill=rim_col)
    # Main chassis
    d.rounded_rectangle([5, 4, w - 5, h - 4], radius=outer_r, fill=body_col, outline=rim_col, width=4)
    d.rounded_rectangle([10, 9, w - 10, h - 9], radius=outer_r - 4, outline=edge_hi, width=1)
    # Transparent inner screen cutout
    mask = Image.new("L", (w, h), 255)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([bezel + 4, bezel + 4, w - bezel - 4, h - bezel - 4], radius=inner_r, fill=0)
    arr = np.asarray(img, dtype=np.uint8).copy()
    arr[:, :, 3] = np.minimum(arr[:, :, 3], np.asarray(mask, dtype=np.uint8))
    img = Image.fromarray(arr, "RGBA")
    # Dynamic Island pill camera cutout on top center
    d2 = ImageDraw.Draw(img)
    iw, ih = 136, 36
    ix0 = (w - iw) // 2
    iy0 = bezel + 18
    d2.rounded_rectangle([ix0, iy0, ix0 + iw, iy0 + ih], radius=18, fill=(6, 8, 12, 255), outline=(45, 55, 72, 160), width=1)
    # Lens glint
    d2.ellipse([ix0 + iw - 28, iy0 + 10, ix0 + iw - 12, iy0 + 26], fill=(18, 28, 48, 255), outline=(56, 78, 110, 200), width=1)
    d2.ellipse([ix0 + iw - 22, iy0 + 14, ix0 + iw - 17, iy0 + 19], fill=(80, 140, 210, 180))
    return img

def make_lightpole(w=160, h=420, night=True):
    """Clean minimalist architectural highway streetlamp PNG/WebP with subtle glow."""
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    pole_col = (52, 62, 76, 255) if night else (148, 160, 174, 255)
    hi_col = (100, 116, 139, 180) if night else (210, 220, 232, 220)
    # Pole shaft
    d.polygon([(30, h), (44, h), (40, 48), (34, 48)], fill=pole_col)
    d.line([(35, h), (36, 50)], fill=hi_col, width=2)
    # Curved arm
    d.line([(37, 52), (55, 28), (118, 28)], fill=pole_col, width=8)
    # Luminaire head
    d.rounded_rectangle([108, 20, 144, 34], radius=5, fill=pole_col)
    if night:
        # Soft radial LED glow
        glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        for r in range(44, 4, -4):
            a = int(12 * (1.0 - r / 44.0) ** 1.6)
            gd.ellipse([126 - r, 34 - int(r * 0.6), 126 + r, 34 + int(r * 0.8)], fill=(140, 220, 255, a))
        img = Image.alpha_composite(img, glow)
        d = ImageDraw.Draw(img)
        d.rounded_rectangle([114, 30, 138, 36], radius=2, fill=(224, 247, 255, 255))
    else:
        d.rounded_rectangle([114, 30, 138, 35], radius=2, fill=(226, 232, 240, 255))
    return img

def make_subwoofer_from_speaker(speaker_rgba):
    """Builds a deep competition SPL subwoofer cone from our photorealistic speaker hardware."""
    s = speaker_rgba.copy().resize((512, 512), Image.Resampling.LANCZOS)
    # Slightly darken inner cone and boost metallic rim sheen
    arr = np.asarray(s, dtype=np.float32)
    rgb = arr[:, :, :3]
    alpha = arr[:, :, 3]
    yy, xx = np.mgrid[0:512, 0:512]
    r = np.sqrt((xx - 256) ** 2 + (yy - 256) ** 2) / 256.0
    # Accentuate gunmetal rim + matte dark cone contrast
    rim_boost = np.clip((r - 0.62) / 0.16, 0.0, 1.0)
    rgb = rgb * (0.86 + 0.24 * rim_boost[:, :, None])
    # Subtle crimson racing stitch ring inside surround
    ring = np.exp(-((r - 0.715) / 0.008) ** 2)
    rgb[:, :, 0] = np.clip(rgb[:, :, 0] + ring * 95.0, 0, 255)
    rgb[:, :, 1] = np.clip(rgb[:, :, 1] + ring * 12.0, 0, 255)
    rgb[:, :, 2] = np.clip(rgb[:, :, 2] + ring * 14.0, 0, 255)
    out = np.dstack([np.clip(rgb, 0, 255), alpha]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")

def make_synth_horizon(base_img, light=False):
    """Clean retro-futuristic golden-amber horizon over deep indigo mountains (zero pink/magenta)."""
    w, h = 1280, 720
    im = Image.new("RGB", (w, h))
    arr = np.zeros((h, w, 3), dtype=np.float32)
    if not light:
        top = np.array([8, 13, 36], dtype=np.float32)
        mid = np.array([20, 32, 72], dtype=np.float32)
        hor = np.array([24, 72, 108], dtype=np.float32)
    else:
        top = np.array([170, 212, 240], dtype=np.float32)
        mid = np.array([218, 232, 244], dtype=np.float32)
        hor = np.array([248, 224, 186], dtype=np.float32)
    for y in range(h):
        t = y / float(h - 1)
        if t < 0.45:
            u = t / 0.45
            arr[y, :, :] = top * (1 - u) + mid * u
        elif t < 0.62:
            u = (t - 0.45) / 0.17
            arr[y, :, :] = mid * (1 - u) + hor * u
        else:
            u = (t - 0.62) / 0.38
            ground_bot = np.array([5, 9, 20], dtype=np.float32) if not light else np.array([214, 222, 232], dtype=np.float32)
            ground_top = np.array([14, 24, 46], dtype=np.float32) if not light else np.array([232, 236, 242], dtype=np.float32)
            arr[y, :, :] = ground_top * (1 - u) + ground_bot * u
    # Crisp sliced golden-amber retro sun centered on horizon
    yy, xx = np.mgrid[0:h, 0:w]
    sx, sy, sr = w * 0.5, h * 0.52, 118.0
    sd = np.sqrt((xx - sx) ** 2 + (yy - sy) ** 2)
    glow = np.exp(-((sd / (sr * 2.2)) ** 2))
    glow_col = np.array([245, 160, 48], dtype=np.float32) if not light else np.array([255, 205, 120], dtype=np.float32)
    arr = np.clip(arr + glow[:, :, None] * glow_col * (0.34 if not light else 0.25), 0, 255)
    sun_mask = (sd <= sr) & (yy <= int(h * 0.58))
    sun_t = np.clip((yy - (sy - sr)) / (sr * 1.9), 0.0, 1.0)
    # Sliced bands in bottom half
    for i in range(5):
        by0 = int(sy + 14 + i * 16)
        by1 = by0 + 2 + i
        sun_mask &= ~((yy >= by0) & (yy <= by1))
    sun_col = np.stack([
        np.full_like(sun_t, 255.0),
        220.0 * (1.0 - sun_t) + 115.0 * sun_t,
        90.0 * (1.0 - sun_t) + 28.0 * sun_t
    ], axis=2)
    arr[sun_mask] = sun_col[sun_mask]
    im = Image.fromarray(arr.astype(np.uint8), "RGB")
    # Blend real subtle atmospheric stars/silhouette from bg_highway_ev_dark when night
    if not light and base_img is not None:
        base_r = fit_16_9(base_img, w, h)
        ba = np.asarray(base_r, dtype=np.float32)
        sky_mask = np.clip((0.55 - np.arange(h)[:, None] / float(h)) / 0.25, 0.0, 1.0)
        blended = np.clip(np.asarray(im, dtype=np.float32) + ba * 0.28 * sky_mask[:, :, None], 0, 255)
        im = Image.fromarray(blended.astype(np.uint8), "RGB")
    # Clean dark indigo mountain ridge silhouettes on left and right
    d = ImageDraw.Draw(im)
    mtn_col = (10, 16, 38) if not light else (142, 166, 196)
    mtn_hi = (32, 168, 210) if not light else (196, 218, 236)
    hy = int(h * 0.58)
    left_pts = [(0, hy), (0, hy - 58), (110, hy - 110), (220, hy - 62), (340, hy - 125), (470, hy - 35), (560, hy)]
    right_pts = [(w, hy), (w, hy - 65), (w - 130, hy - 132), (w - 260, hy - 55), (w - 380, hy - 98), (w - 520, hy - 28), (w - 570, hy)]
    d.polygon(left_pts, fill=mtn_col)
    d.polygon(right_pts, fill=mtn_col)
    d.line(left_pts[1:], fill=mtn_hi, width=2)
    d.line(right_pts[1:], fill=mtn_hi, width=2)
    d.line([(0, hy), (w, hy)], fill=(34, 211, 238) if not light else (56, 189, 248), width=2)
    return im

def main():
    saved = []
    # 1. Process direct generated panoramic backgrounds
    direct_map = [
        "bg_kazevel_dark",
        "bg_luxury_dark", "bg_luxury_light",
        "bg_cyber_dark",
        "bg_overland_dark", "bg_overland_light",
        "bg_jdm_dark",
        "bg_clean_light_light",
        "bg_car_audio_dark", "bg_car_audio_light",
        "bg_spl_carbon_dark",
        "bg_open_show_dark", "bg_open_show_light",
        "bg_highway_ev_dark",
        "bg_split_dark",
    ]
    loaded = {}
    for name in direct_map:
        p = find_art(name)
        if not p:
            print(f"MISSING: {name}")
            continue
        im = Image.open(p)
        loaded[name] = im
        out_os = os.path.join(OS_THEMES, f"{name}.webp")
        sz = save_webp(fit_16_9(im, 1280, 720), out_os, quality=84)
        saved.append((f"assets/themes/{name}.webp", sz))

    # 2. Calibrated Dark/Light companion pairs (strictly derived from our real generated scenes)
    companions = {
        "bg_kazevel_light": tint_grade(loaded["bg_kazevel_dark"], (1.06, 1.09, 1.12), brightness=1.68, contrast=0.92, saturation=1.18, add_rgb=(32, 42, 54)),
        "bg_cyber_light": tint_grade(loaded["bg_cyber_dark"], (1.0, 1.04, 1.08), brightness=2.05, contrast=0.82, saturation=0.72, add_rgb=(128, 136, 148)),
        "bg_jdm_light": tint_grade(loaded["bg_jdm_dark"], (1.04, 1.08, 1.14), brightness=1.78, contrast=0.90, saturation=1.12, add_rgb=(36, 48, 62)),
        "bg_split_light": tint_grade(loaded["bg_split_dark"], (0.98, 1.0, 1.03), brightness=1.95, contrast=0.75, saturation=0.35, add_rgb=(162, 170, 182)),
        "bg_spl_carbon_light": tint_grade(loaded["bg_spl_carbon_dark"], (1.0, 1.01, 1.03), brightness=1.88, contrast=0.82, saturation=0.18, add_rgb=(105, 110, 118)),
        "bg_clean_light_dark": tint_grade(loaded["bg_clean_light_light"], (0.58, 0.68, 0.88), brightness=0.34, contrast=1.16, saturation=0.68, add_rgb=(4, 10, 24)),
        "bg_bento_map_dark": fit_16_9(loaded["bg_kazevel_dark"], 1280, 720).filter(ImageFilter.GaussianBlur(radius=4)),
        "bg_bento_map_light": tint_grade(fit_16_9(loaded["bg_clean_light_light"], 1280, 720).filter(ImageFilter.GaussianBlur(radius=5)), (0.96, 1.0, 1.04), brightness=1.08, contrast=0.88, saturation=0.65),
        "bg_sound_stage_dark": tint_grade(loaded["bg_car_audio_dark"], (0.88, 1.04, 1.08), brightness=0.96, contrast=1.06, saturation=1.05),
        "bg_sound_stage_light": tint_grade(loaded["bg_car_audio_light"], (0.95, 1.0, 1.04), brightness=1.04, contrast=0.96, saturation=0.85),
        "bg_highway_ev_light": tint_grade(loaded["bg_highway_ev_dark"], (0.98, 1.03, 1.10), brightness=1.90, contrast=0.78, saturation=0.62, add_rgb=(110, 122, 138)),
        "bg_highway_pearl_light": fit_16_9(loaded["bg_clean_light_light"], 1280, 720),
        "bg_highway_pearl_dark": tint_grade(loaded["bg_clean_light_light"], (0.58, 0.68, 0.90), brightness=0.36, contrast=1.18, saturation=0.62, add_rgb=(6, 14, 30)),
        "bg_highway_synth_dark": make_synth_horizon(loaded["bg_highway_ev_dark"], light=False),
        "bg_highway_synth_light": make_synth_horizon(loaded["bg_highway_ev_dark"], light=True),
    }
    for name, im in companions.items():
        sz = save_webp(fit_16_9(im, 1280, 720), os.path.join(OS_THEMES, f"{name}.webp"), quality=82)
        saved.append((f"assets/themes/{name}.webp", sz))

    # 3. Seamless tileable textures (512x512 WebP)
    tex_ev_path = find_art("tex_asphalt_ev")
    tex_ev = Image.open(tex_ev_path).convert("RGB")
    sz = save_webp(make_seamless_tile(tex_ev, 512), os.path.join(OS_THEMES, "tex_asphalt_ev.webp"), quality=82)
    saved.append(("assets/themes/tex_asphalt_ev.webp", sz))

    # Synthwave asphalt (midnight navy + crisp cyan stripes — NO pink)
    t_synth = tint_grade(tex_ev, (0.72, 0.95, 1.45), brightness=0.92, contrast=1.18, saturation=1.15, add_rgb=(2, 8, 22))
    sz = save_webp(make_seamless_tile(t_synth, 512), os.path.join(OS_THEMES, "tex_asphalt_synth.webp"), quality=82)
    saved.append(("assets/themes/tex_asphalt_synth.webp", sz))

    # Day asphalt (neutral sunlit gray)
    t_day = tint_grade(tex_ev, (1.02, 1.02, 1.0), brightness=1.68, contrast=0.88, saturation=0.25, add_rgb=(36, 36, 36))
    sz = save_webp(make_seamless_tile(t_day, 512), os.path.join(OS_THEMES, "tex_asphalt_day.webp"), quality=82)
    saved.append(("assets/themes/tex_asphalt_day.webp", sz))

    # Tesla lane asphalt (clean minimal slate-blue)
    t_tesla = tint_grade(tex_ev, (0.82, 0.96, 1.22), brightness=1.08, contrast=0.95, saturation=0.65, add_rgb=(8, 16, 28)).filter(ImageFilter.GaussianBlur(radius=1.0))
    sz = save_webp(make_seamless_tile(t_tesla, 512), os.path.join(OS_THEMES, "tex_asphalt_tesla.webp"), quality=82)
    saved.append(("assets/themes/tex_asphalt_tesla.webp", sz))

    # Real 3K Carbon Fiber tile from center of our generated bg_spl_carbon_dark
    cf_src = fit_16_9(loaded["bg_spl_carbon_dark"], 1280, 720).crop((340, 140, 940, 580))
    sz = save_webp(make_seamless_tile(cf_src, 512), os.path.join(OS_THEMES, "tex_carbon_3k.webp"), quality=84)
    saved.append(("assets/themes/tex_carbon_3k.webp", sz))

    # Real brushed metal tile from center of bg_car_audio_dark
    bm_src = fit_16_9(loaded["bg_car_audio_dark"], 1280, 720).crop((360, 220, 920, 540))
    sz = save_webp(make_seamless_tile(bm_src, 512), os.path.join(OS_THEMES, "tex_brushed_metal.webp"), quality=82)
    saved.append(("assets/themes/tex_brushed_metal.webp", sz))

    # Real acoustic grille tile from corner of bg_car_audio_dark
    ag_src = fit_16_9(loaded["bg_car_audio_dark"], 1280, 720).crop((40, 420, 320, 680))
    sz = save_webp(make_seamless_tile(ag_src, 512), os.path.join(OS_THEMES, "tex_acoustic_grille.webp"), quality=82)
    saved.append(("assets/themes/tex_acoustic_grille.webp", sz))

    # 4. Audio hardware & lightpole & smartphone frames (transparent RGBA WebP)
    spk_path = find_art("hw_speaker_mini")
    spk_rgba = circular_alpha_from_black(Image.open(spk_path), size=512, threshold=24, radius_frac=0.452)
    sz = save_webp(spk_rgba, os.path.join(OS_THEMES, "hw_speaker_mini.webp"), quality=88)
    saved.append(("assets/themes/hw_speaker_mini.webp", sz))

    sub_rgba = make_subwoofer_from_speaker(spk_rgba)
    sz = save_webp(sub_rgba, os.path.join(OS_THEMES, "hw_subwoofer_cone.webp"), quality=88)
    saved.append(("assets/themes/hw_subwoofer_cone.webp", sz))

    # Copy/optimize existing real metallic hardware knobs/domes into hw_* names
    for src_name, dst_name in [
        ("ss_knob_chrome.webp", "hw_volume_knob.webp"),
        ("ss_amp_dome_on.webp", "hw_amp_dome_on.webp"),
        ("ss_amp_dome_off.webp", "hw_amp_dome_off.webp"),
    ]:
        sp = os.path.join(OS_THEMES, src_name)
        if os.path.exists(sp):
            im = Image.open(sp).convert("RGBA")
            sz = save_webp(im, os.path.join(OS_THEMES, dst_name), quality=88)
            saved.append((f"assets/themes/{dst_name}", sz))

    for light, fname in [(False, "hw_phone_frame_dark.webp"), (True, "hw_phone_frame_light.webp")]:
        pf = make_phone_frame(540, 1080, light=light)
        sz = save_webp(pf, os.path.join(OS_THEMES, fname), quality=88)
        saved.append((f"assets/themes/{fname}", sz))

    for night, fname in [(True, "prop_lightpole_night.webp"), (False, "prop_lightpole_day.webp")]:
        lp = make_lightpole(160, 420, night=night)
        sz = save_webp(lp, os.path.join(OS_THEMES, fname), quality=86)
        saved.append((f"assets/themes/{fname}", sz))

    # 5. Generate clean 480x270 thumbnails for all 17 independent themes (Android carousel + Web gallery!)
    thumb_map = [
        ("gresoft_classic", "bg_kazevel_dark"),
        ("luxury_oem_minimalist", "bg_luxury_light"),
        ("split_drive_pro", "bg_split_dark"),
        ("cyber_motorsport_hud", "bg_cyber_dark"),
        ("bento_amoled_pure_black", None),
        ("overland_tactical_4x4", "bg_overland_dark"),
        ("jdm_midnight_street", "bg_jdm_dark"),
        ("bento_map", "bg_bento_map_dark"),
        ("tesla_road", "bg_highway_ev_dark"),
        ("clean_light", "bg_clean_light_light"),
        ("car_audio", "bg_car_audio_dark"),
        ("sound_stage_pro", "bg_sound_stage_dark"),
        ("open_show", "bg_open_show_dark"),
        ("spl_carbon", "bg_spl_carbon_dark"),
        ("highway_ev_dark", "bg_highway_ev_dark"),
        ("highway_synthwave_80s", "bg_highway_synth_dark"),
        ("highway_day_pearl", "bg_highway_pearl_light"),
    ]
    for tid, bg_name in thumb_map:
        if bg_name:
            bg_path = os.path.join(OS_THEMES, f"{bg_name}.webp")
            t_im = Image.open(bg_path).convert("RGB")
        else:
            # Pure AMOLED black with subtle emerald/cyan edge ambient
            t_im = Image.new("RGB", (1280, 720), (2, 4, 8))
            d = ImageDraw.Draw(t_im)
            d.ellipse([-200, -150, 700, 650], fill=(4, 28, 24))
            d.ellipse([650, 120, 1450, 820], fill=(6, 22, 44))
            t_im = t_im.filter(ImageFilter.GaussianBlur(radius=90))
        # Android thumbnail
        sz = save_webp(fit_16_9(t_im, 480, 270), os.path.join(OS_THEMES, f"thumb_{tid}.webp"), quality=80)
        saved.append((f"assets/themes/thumb_{tid}.webp", sz))
        # Web crisp background image (dark + light!)
        save_webp(fit_16_9(t_im, 1280, 720), os.path.join(WEB_IMAGES, f"theme_{tid}_dark.webp"), quality=84)

    # Also copy matching dark/light backgrounds to web public/images/ for interactive gallery!
    web_bg_pairs = [
        ("gresoft_classic", "bg_kazevel_dark", "bg_kazevel_light"),
        ("luxury_oem_minimalist", "bg_luxury_dark", "bg_luxury_light"),
        ("split_drive_pro", "bg_split_dark", "bg_split_light"),
        ("cyber_motorsport_hud", "bg_cyber_dark", "bg_cyber_light"),
        ("overland_tactical_4x4", "bg_overland_dark", "bg_overland_light"),
        ("jdm_midnight_street", "bg_jdm_dark", "bg_jdm_light"),
        ("bento_map", "bg_bento_map_dark", "bg_bento_map_light"),
        ("tesla_road", "bg_highway_ev_dark", "bg_highway_ev_light"),
        ("clean_light", "bg_clean_light_dark", "bg_clean_light_light"),
        ("car_audio", "bg_car_audio_dark", "bg_car_audio_light"),
        ("sound_stage_pro", "bg_sound_stage_dark", "bg_sound_stage_light"),
        ("open_show", "bg_open_show_dark", "bg_open_show_light"),
        ("spl_carbon", "bg_spl_carbon_dark", "bg_spl_carbon_light"),
        ("highway_ev_dark", "bg_highway_ev_dark", "bg_highway_ev_light"),
        ("highway_synthwave_80s", "bg_highway_synth_dark", "bg_highway_synth_light"),
        ("highway_day_pearl", "bg_highway_pearl_dark", "bg_highway_pearl_light"),
    ]
    for tid, dark_n, light_n in web_bg_pairs:
        for mode, src_n in [("dark", dark_n), ("light", light_n)]:
            sp = os.path.join(OS_THEMES, f"{src_n}.webp")
            if os.path.exists(sp):
                im = Image.open(sp).convert("RGB")
                save_webp(fit_16_9(im, 1280, 720), os.path.join(WEB_IMAGES, f"theme_{tid}_{mode}.webp"), quality=84)
    # Bento AMOLED light web image
    am_l = Image.new("RGB", (1280, 720), (241, 245, 249))
    dl = ImageDraw.Draw(am_l)
    dl.ellipse([-180, -140, 720, 620], fill=(209, 250, 229))
    dl.ellipse([660, 120, 1460, 820], fill=(224, 242, 254))
    am_l = am_l.filter(ImageFilter.GaussianBlur(radius=95))
    save_webp(am_l, os.path.join(WEB_IMAGES, "theme_bento_amoled_pure_black_light.webp"), quality=82)
    am_d = Image.new("RGB", (1280, 720), (2, 4, 8))
    dd = ImageDraw.Draw(am_d)
    dd.ellipse([-200, -150, 700, 650], fill=(4, 28, 24))
    dd.ellipse([650, 120, 1450, 820], fill=(6, 22, 44))
    am_d = am_d.filter(ImageFilter.GaussianBlur(radius=90))
    save_webp(am_d, os.path.join(WEB_IMAGES, "theme_bento_amoled_pure_black_dark.webp"), quality=82)

    # Also update res/drawable-nodpi/bg_*.webp used as fallback resources
    nodpi_copies = [
        ("bg_luxury_light.webp", "bg_luxury.webp"),
        ("bg_split_dark.webp", "bg_split.webp"),
        ("bg_cyber_dark.webp", "bg_cyber.webp"),
        ("bg_overland_dark.webp", "bg_overland.webp"),
        ("bg_jdm_dark.webp", "bg_jdm.webp"),
        ("bg_highway_synth_dark.webp", "bg_retro.webp"),
    ]
    for src_n, dst_n in nodpi_copies:
        sp = os.path.join(OS_THEMES, src_n)
        if os.path.exists(sp):
            im = Image.open(sp).convert("RGB")
            save_webp(im, os.path.join(OS_NODPI, dst_n), quality=82)

    total_kb = sum(s for _, s in saved) / 1024.0
    print(f"PROCESSED {len(saved)} Android assets ({total_kb:.1f} KB total) + 34 web theme backgrounds.")

if __name__ == "__main__":
    main()
