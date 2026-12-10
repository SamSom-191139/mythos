// @id akwam
// @name Akwam
// @version 1.0.0
// @category MOVIES_TV

async function getStreams(media) {
  var base = "https://akwam.ss";
  var res = await fetch(base + "/search?q=" + encodeURIComponent(media.title), {
    headers: { "Referer": base + "/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var pattern = media.type === "TV"
    ? /href=["'](https?:\/\/akwam\.ss\/series\/[^"']+)["']/i
    : /href=["'](https?:\/\/akwam\.ss\/movie\/[^"']+)["']/i;
  var entryMatch = searchHtml.match(pattern);
  if (!entryMatch) return [];
  var entryUrl = entryMatch[1];

  var entryRes = await fetch(entryUrl, { headers: { "Referer": base + "/" } });
  if (!entryRes.ok) return [];
  var entryHtml = await entryRes.text();

  var targetUrl = entryUrl;
  var pageHtml = entryHtml;
  if (media.type === "TV" && media.episode) {
    var epRegex = new RegExp("href=[\"'](https?:\\/\\/akwam\\.ss\\/episode\\/[^\"']*-" + media.episode + "(?:[^0-9\"']|$)[^\"']*)[\"']", "i");
    var epMatch = entryHtml.match(epRegex);
    if (epMatch) {
      targetUrl = epMatch[1];
      var epRes = await fetch(targetUrl, { headers: { "Referer": entryUrl } });
      if (epRes.ok) pageHtml = await epRes.text();
    }
  }

  var found = extractFromHtml(pageHtml, targetUrl, "Akwam");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "Akwam", referer: entryUrl, isDirectStream: false }];
}
