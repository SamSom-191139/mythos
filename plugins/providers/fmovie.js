// @id fmovie
// @name FMovies (4K)
// @version 1.0.0
// @category MOVIES_TV

async function getStreams(media) {
  var base = "https://fmovie.cab";
  var res = await fetch(base + "/?s=" + encodeURIComponent(media.title), {
    headers: { "Referer": base + "/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var match = searchHtml.match(/href=["'](https?:\/\/fmovie\.cab\/[^"']+)["']/i);
  if (!match) return [];
  var targetUrl = match[1];

  var pageRes = await fetch(targetUrl, { headers: { "Referer": base + "/" } });
  if (!pageRes.ok) return [];
  var pageHtml = await pageRes.text();

  var found = extractFromHtml(pageHtml, targetUrl, "FMovies");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "FMovies", referer: base + "/", isDirectStream: false }];
}
