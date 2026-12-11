# Local preview of every Play store screenshot set: writes
# fastlane/metadata/android/screenshots.html (git-ignored) from what is on disk
# under <metadata>/<locale>/images/, never from screengrab's own page (which
# links screengrab's timestamped captures, renamed or moved by the lanes
# afterwards). The `screenshots_preview` lane runs it, and so does every lane
# that changes images, right after screengrab and as its last step.
#
# Each section also checks the set on disk against Play's requirement for that
# section (image count, pixel sizes and aspect ratio) and says whether it meets
# it, so a short or wrong-ratio set shows on the page.
#
# Plain Ruby with no fastlane dependency, so it also runs on its own:
#   ruby fastlane/screenshots_preview.rb [metadata dir]
# (default: fastlane/metadata/android next to this file). Prints the page path.
require "cgi"
require "erb"

module NubecitaScreenshotsPreview
  # In order of preference when a screen has the same image twice (a .jpg
  # store image next to a .png of the same name).
  IMAGE_EXTENSIONS = %w[.jpg .jpeg .png].freeze

  # A raw capture screengrab pulled but no lane relocated yet
  # (01_feed_1780383507366.png). Not a store image: left out of the page.
  TIMESTAMPED = /_\d{6,}\z/

  SOURCE_LOCALE = "en-US"

  # The `screenshots_store_set` foldable sets (marketing images), in order. A
  # set directory found on disk but not named here (other than store/) is
  # shown after these.
  FOLDABLE_SETS = %w[1x1-unfolded 4x3-unfolded 10x16-folded].freeze
  FOLDABLE_STORE_DIR = "store"

  PLAY_HELP = "Play Console Help, \"Add preview assets to showcase your app\" " \
              "(support.google.com/googleplay/android-developer/answer/9866151), read 2026-12-03"

  LANE_UPLOAD = "Committed in the repository and uploaded to Play by the <code>upload_screenshots</code> lane."
  HAND_UPLOAD = "Play's API has no image type for this section: the store images are committed in the " \
                "repository and uploaded by hand in Play Console " \
                "(<code>docs/adaptive-testing.md</code>, \"Store screenshots\")."

  LARGE_SCREENS = {
    text: "Large screens: at least 4 (at most 8), each side 1,080–7,680 px, 16:9 landscape or 9:16 portrait (#{PLAY_HELP}).",
    min: 4, max: 8, side: [1080, 7680], ratios: [[16, 9], [9, 16]],
  }.freeze

  # The tablet set (2560 x 1440, no caption) follows the Large screens
  # guidance. Play's hard limits for standard tablet screenshots are the count,
  # the sides and 2.3:1, so those are checked and the 16:9 / 9:16 ratio is
  # shown as guidance.
  TABLET = {
    text: "Tablet: at least 4 (at most 8), each side 1,080–7,680 px; \"for standard phone and tablet " \
          "screenshots, the maximum dimension can't be more than 2.3 times as long as the minimum " \
          "dimension\"; 16:9 landscape or 9:16 portrait recommended (#{PLAY_HELP}).",
    min: 4, max: 8, side: [1080, 7680], max_ratio: 2.3,
    guidance_ratios: [[16, 9], [9, 16]], guidance: "Play's large-screen guidance (16:9 or 9:16)",
  }.freeze

  # Sections in page order.
  #   dir        bucket under images/
  #   framed     the store image is the framed file (raw only until framed);
  #              false: the raw / unframed file is the store image
  #   source_only  store images exist for en-US only; Play shows the default
  #              language's images for the other locales
  #   req        Play's requirement, checked against the store images
  SECTIONS = [
    {
      title: "Phone", dir: "phoneScreenshots", framed: true, note: LANE_UPLOAD,
      req: {
        text: "Phone: \"between 2 and 8 phone screenshots (PNG or JPEG, up to 8 MB each, with each side " \
              "between 320 px and 3,840 px)\"; \"the maximum dimension can't be more than 2.3 times as long " \
              "as the minimum dimension\" (#{PLAY_HELP}).",
        min: 2, max: 8, side: [320, 3840], max_ratio: 2.3, max_bytes: 8_000_000,
      },
    },
    {
      title: "Foldable", dir: "foldableScreenshots", framed: false, source_only: true, foldable: true,
      note: "#{HAND_UPLOAD} The store set is <code>foldableScreenshots/store/</code>: raw captures of " \
            "the three shapes, unframed (lane <code>foldable_store_selection</code>). The per-shape " \
            "framed images below it are marketing images, not Play's foldable screenshots: their " \
            "ratios are not the foldable ones.",
      req: {
        text: "Foldables: between 3 and 8, each side 960–3,840 px, at least one 1:1 unfolded, one 4:3 " \
              "landscape unfolded and one 10:16 portrait folded; ratios 4:3, 3:4, 16:10, 10:16, 1:1, " \
              "16:9 or 9:16 (#{PLAY_HELP}).",
        min: 3, max: 8, side: [960, 3840],
        ratios: [[4, 3], [3, 4], [16, 10], [10, 16], [1, 1], [16, 9], [9, 16]],
        must_include: [[1, 1], [4, 3], [10, 16]],
      },
    },
    { title: "Tablet", dir: "tenInchScreenshots", framed: true, note: LANE_UPLOAD, req: TABLET },
    {
      title: "Wear", dir: "wearScreenshots", framed: false, source_only: true,
      note: "#{LANE_UPLOAD} Published unframed (Play rejects framed Wear screenshots). " \
            "A language without its own Wear set shows the en-US one on Play.",
      req: {
        text: "Wear: up to 8, square (1:1), unframed (from the repository's Wear lane notes, not " \
              "re-read from Play's page).",
        min: 1, max: 8, ratios: [[1, 1]],
      },
    },
    {
      title: "Desktop", dir: "desktopScreenshots", framed: false, source_only: true,
      note: "Play's Large screens (Chromebook) section. #{HAND_UPLOAD} Store images at the top of the " \
            "folder; the raw captures are in <code>raw/</code>.",
      req: LARGE_SCREENS,
    },
    {
      title: "XR", dir: "xrScreenshots", framed: false, source_only: true,
      note: "Play's Android XR section. #{HAND_UPLOAD} Store images at the top of the folder; the raw " \
            "captures are in <code>raw/</code>.",
      req: {
        text: "Android XR: 4 to 8, PNG or JPEG up to 15 MB, 16:9 or 9:16, each side 720–7,680 px " \
              "(Play Console's upload form, 2026-12-11; its Help page said 8:5, and an 8:5 image is refused).",
        min: 4, max: 8, side: [720, 7680], ratios: [[16, 9], [9, 16]], max_bytes: 15_000_000,
      },
    },
  ].freeze

  module_function

  def default_metadata_dir
    File.expand_path("metadata/android", __dir__)
  end

  # Locale directories that hold an images/ directory; en-US first, then the
  # rest by name.
  def locales(metadata_dir)
    found = Dir.children(metadata_dir).select { |d| File.directory?(File.join(metadata_dir, d, "images")) }
    found.sort_by { |d| [d == SOURCE_LOCALE ? 0 : 1, d] }
  end

  # [width, height] of a PNG or JPEG, read from its header; nil if unknown.
  def dimensions(path)
    File.open(path, "rb") do |f|
      head = f.read(24).to_s
      return head[16, 8].unpack("NN") if head.start_with?("\x89PNG".b)
      return nil unless head.start_with?("\xFF\xD8".b)
      f.seek(2)
      loop do
        marker = f.read(2)
        return nil unless marker && marker.getbyte(0) == 0xFF
        type = marker.getbyte(1)
        length = f.read(2).unpack1("n")
        if (0xC0..0xCF).cover?(type) && ![0xC4, 0xC8, 0xCC].include?(type)
          height, width = f.read(5).unpack("xnn")
          return [width, height]
        end
        f.seek(length - 2, IO::SEEK_CUR)
      end
    end
  rescue StandardError
    nil
  end

  # The store image for each screen in [dir], sorted by file name. Each entry
  # is { path:, name:, framed:, size: }. A framed set shows a screen's framed
  # file (*_framed.jpg before *_framed.png) and falls back to the raw capture
  # when there is none yet; an unframed set shows the unframed files only.
  def store_images(dir, framed:)
    return [] unless File.directory?(dir)
    screens = Hash.new { |h, k| h[k] = { raw: [], framed: [] } }
    Dir.children(dir).sort.each do |file|
      ext = File.extname(file).downcase
      next unless IMAGE_EXTENSIONS.include?(ext)
      next unless File.file?(File.join(dir, file))
      base = File.basename(file, File.extname(file))
      if base.end_with?("_framed")
        screens[base.delete_suffix("_framed")][:framed] << file
      elsif !base.match?(TIMESTAMPED)
        screens[base][:raw] << file
      end
    end
    screens.keys.sort.filter_map do |screen|
      files = screens[screen]
      pick_framed = framed && !files[:framed].empty?
      candidates = pick_framed ? files[:framed] : files[:raw]
      next if candidates.empty?
      chosen = candidates.min_by { |f| [IMAGE_EXTENSIONS.index(File.extname(f).downcase), f] }
      path = File.join(dir, chosen)
      { path: path, name: File.basename(chosen, File.extname(chosen)), framed: pick_framed, size: dimensions(path) }
    end
  end

  def ratio?(size, (rw, rh))
    w, h = size
    (w * rh - h * rw).abs <= 0.005 * w * rh
  end

  # The ratio of [size]: the name of one of [named] ([w, h] pairs) when it
  # matches (1260 x 2016 reads 10:16, not 5:8), else the reduced fraction.
  def ratio_label(size, named = [])
    match = named.find { |r| ratio?(size, r) }
    return match.join(":") if match
    w, h = size
    g = w.gcd(h)
    rw, rh = w / g, h / g
    rw > 50 ? format("%.3f:1", w.to_f / h) : "#{rw}:#{rh}"
  end

  # [meets?, what is on disk, guidance note or nil] for [images] against [req].
  def check(images, req)
    named = (req[:ratios] || []) + (req[:must_include] || []) + (req[:guidance_ratios] || [])
    sizes = images.map { |i| i[:size] }
    problems = []
    if sizes.any?(&:nil?)
      problems << "size unreadable"
      sizes = sizes.compact
    end
    n = images.size
    problems << "#{n} image(s), fewer than #{req[:min]}" if req[:min] && n < req[:min]
    problems << "#{n} images, more than #{req[:max]}" if req[:max] && n > req[:max]
    if (lo, hi = req[:side])
      problems << "a side outside #{lo}–#{hi} px" if sizes.any? { |s| s.min < lo || s.max > hi }
    end
    if req[:max_ratio] && sizes.any? { |s| s.max > req[:max_ratio] * s.min }
      problems << "a longer side over #{req[:max_ratio]} times the shorter"
    end
    if req[:ratios]
      off = sizes.reject { |s| req[:ratios].any? { |r| ratio?(s, r) } }
      problems << "#{off.size} image(s) at another ratio (#{off.map { |s| ratio_label(s, named) }.uniq.join(', ')})" unless off.empty?
    end
    (req[:must_include] || []).each do |r|
      problems << "no #{r.join(':')} image" unless sizes.any? { |s| ratio?(s, r) }
    end
    if (mw, mh = req[:min_size])
      problems << "an image under #{mw} × #{mh}" if sizes.any? { |s| s.max < [mw, mh].max || s.min < [mw, mh].min }
    end
    if req[:max_bytes] && images.any? { |i| File.size(i[:path]) > req[:max_bytes] }
      problems << "a file over #{req[:max_bytes] / 1_000_000} MB"
    end
    guidance = nil
    if req[:guidance_ratios]
      off = sizes.reject { |s| req[:guidance_ratios].any? { |r| ratio?(s, r) } }
      guidance = "Does not follow #{req[:guidance]}: #{off.size} image(s) at #{off.map { |s| ratio_label(s, named) }.uniq.join(', ')}" unless off.empty?
    end
    found = sizes.map { |s| "#{s[0]} × #{s[1]} (#{ratio_label(s, named)})" }.tally.map { |k, c| "#{c} × #{k}" }.join(", ")
    disk = n.zero? ? "no images" : "#{n} image#{n == 1 ? '' : 's'}: #{found}"
    [problems.empty?, problems.empty? ? disk : "#{disk}; #{problems.join('; ')}", guidance]
  end

  # Rows of one section: [{ label:, locale:, images:, store:, heading: }].
  def rows(metadata_dir, section, locale_list)
    framed = section[:framed]
    if section[:foldable]
      out = locale_list.map do |loc|
        dir = File.join(metadata_dir, loc, "images", section[:dir], FOLDABLE_STORE_DIR)
        { label: "#{loc} · store set", locale: loc, set: "store", store: true, images: store_images(dir, framed: false) }
      end
      on_disk = locale_list.flat_map do |loc|
        d = File.join(metadata_dir, loc, "images", section[:dir])
        File.directory?(d) ? Dir.children(d).select { |s| File.directory?(File.join(d, s)) } : []
      end
      sets = FOLDABLE_SETS + (on_disk.uniq.sort - FOLDABLE_SETS - [FOLDABLE_STORE_DIR])
      marketing = locale_list.flat_map do |loc|
        sets.map do |set|
          dir = File.join(metadata_dir, loc, "images", section[:dir], set)
          { label: "#{loc} · #{set}", locale: loc, set: set, store: false, marketing: true,
            images: store_images(dir, framed: true) }
        end
      end
      out + [{ heading: "Marketing images: framed, per shape (not the store set)" }] + marketing
    else
      locale_list.map do |loc|
        dir = File.join(metadata_dir, loc, "images", section[:dir])
        { label: loc, locale: loc, store: true, images: store_images(dir, framed: framed) }
      end
    end
  end

  def h(text)
    CGI.escapeHTML(text.to_s)
  end

  # A relative, URL-encoded link from the page (in [metadata_dir]) to [path].
  def href(metadata_dir, path)
    rel = path.delete_prefix(File.join(metadata_dir, ""))
    rel.split("/").map { |seg| ERB::Util.url_encode(seg) }.join("/")
  end

  CSS = <<~CSS.freeze
    :root { color-scheme: light dark; --fg: #1b1b1f; --bg: #fafafa; --muted: #5f5f66; --line: #d6d6dc; --ok: #1f7a3a; --bad: #b3261e; }
    @media (prefers-color-scheme: dark) { :root { --fg: #e6e6ea; --bg: #121216; --muted: #a3a3ad; --line: #34343c; --ok: #7fd49b; --bad: #ffb4ab; } }
    body { margin: 0 auto; padding: 16px 24px 48px; max-width: 2400px; background: var(--bg); color: var(--fg); font: 15px/1.45 system-ui, -apple-system, "Segoe UI", sans-serif; }
    h2 { margin: 40px 0 4px; padding-top: 16px; border-top: 1px solid var(--line); }
    h3 { margin: 20px 0 8px; font-size: 15px; }
    h4 { margin: 28px 0 0; font-size: 14px; color: var(--muted); }
    .note, .empty, .meta, .req { color: var(--muted); }
    .note, .req { margin: 0 0 8px; max-width: 80em; }
    .ok { color: var(--ok); font-weight: 600; }
    .bad { color: var(--bad); font-weight: 600; }
    .guide { color: var(--fg); font-style: italic; }
    .row { display: flex; flex-wrap: wrap; gap: 12px; }
    figure { margin: 0; }
    figure img { display: block; height: 280px; width: auto; border: 1px solid var(--line); border-radius: 6px; }
    .marketing figure img { height: 200px; }
    figcaption { font-size: 12px; color: var(--muted); padding-top: 4px; }
    code { font-size: 0.92em; }
  CSS

  # The page's HTML for [metadata_dir], plus a summary: [[section, label, count, verdict]].
  def render(metadata_dir)
    locale_list = locales(metadata_dir)
    summary = []
    out = +""
    out << "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n"
    out << "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
    out << "<title>Nubecita store screenshots</title>\n<style>\n#{CSS}</style>\n</head>\n<body>\n"
    out << "<h1>Nubecita store screenshots</h1>\n"
    out << "<p class=\"meta\">Generated from <code>fastlane/metadata/android/&lt;locale&gt;/images/</code> " \
           "by <code>bundle exec fastlane screenshots_preview</code> (and by every screenshot lane). " \
           "Each image is the store image for one screen. Locales: #{h(locale_list.join(', '))}.</p>\n"
    SECTIONS.each do |section|
      out << "\n<section id=\"#{h(section[:dir])}\">\n<h2>#{h(section[:title])}</h2>\n"
      out << "<p class=\"note\"><code>#{h(section[:dir])}</code>. #{section[:note]}</p>\n"
      out << "<p class=\"req\">Play: #{h(section[:req][:text])}</p>\n"
      section_rows = rows(metadata_dir, section, locale_list)
      out << "<p class=\"empty\">no captures yet</p>\n" if section_rows.empty?
      in_marketing = false
      section_rows.each do |row|
        if row[:heading]
          out << "<h4>#{h(row[:heading])}</h4>\n<div class=\"marketing\">\n"
          in_marketing = true
          next
        end
        images = row[:images]
        out << "<h3>#{h(row[:label])}</h3>\n"
        if row[:store] && section[:source_only] && row[:locale] != SOURCE_LOCALE && images.empty?
          out << "<p class=\"empty\">uses the en-US images</p>\n"
          summary << [section[:title], row[:label], 0, "uses en-US"]
          next
        end
        if row[:store] && !images.empty?
          ok, disk, guidance = check(images, section[:req])
          verdict = ok ? "meets" : "does not meet"
          css = ok ? "ok" : "bad"
          out << "<p class=\"req\"><span class=\"#{css}\">#{verdict == 'meets' ? 'Meets' : 'Does not meet'} " \
                 "Play's requirement</span> — on disk: #{h(disk)}.</p>\n"
          out << "<p class=\"req\"><span class=\"guide\">#{h(guidance)}.</span></p>\n" if guidance
          summary << [section[:title], row[:label], images.size, guidance ? "#{verdict} (guidance not followed)" : verdict]
        else
          summary << [section[:title], row[:label], images.size, row[:store] ? "no captures" : "marketing"]
        end
        if images.empty?
          out << "<p class=\"empty\">no captures yet</p>\n"
          next
        end
        out << "<div class=\"row\">\n"
        images.each do |img|
          link = href(metadata_dir, img[:path])
          kind = if img[:framed] then "framed"
                 elsif row[:marketing] || section[:framed] then "raw capture, not framed yet"
                 else "unframed"
                 end
          alt = [section[:title], row[:locale], row[:set], img[:name]].compact.join(", ") + " (#{kind})"
          dims = img[:size] ? " · #{img[:size][0]} × #{img[:size][1]}" : ""
          note = kind == "raw capture, not framed yet" ? " (not framed)" : ""
          out << "<figure><a href=\"#{h(link)}\"><img src=\"#{h(link)}\" alt=\"#{h(alt)}\"></a>" \
                 "<figcaption>#{h(img[:name] + note + dims)}</figcaption></figure>\n"
        end
        out << "</div>\n"
      end
      out << "</div>\n" if in_marketing
      out << "</section>\n"
    end
    out << "</body>\n</html>\n"
    [out, summary]
  end

  # Write <metadata_dir>/screenshots.html from scratch. Returns [path, summary].
  def write(metadata_dir = default_metadata_dir)
    html, summary = render(metadata_dir)
    path = File.join(metadata_dir, "screenshots.html")
    File.write(path, html)
    [path, summary]
  end
end

if $PROGRAM_NAME == __FILE__
  path, summary = NubecitaScreenshotsPreview.write(File.expand_path(ARGV[0] || NubecitaScreenshotsPreview.default_metadata_dir))
  summary.each { |section, label, count, verdict| puts format("%-9s %-30s %2d  %s", section, label, count, verdict) }
  puts path
end
