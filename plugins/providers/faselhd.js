// @id faselhd
// @name FaselHD
// @version 1.0.0
// @category MOVIES_TV

async function getStreams(media) {
  var base = "https://faselhd.cc";
  var res = await fetch(base + "/?s=" + encodeURIComponent(media.title), {
    headers: { "Referer": base + "/" }
  });
  if (!res.ok) return [];
  var searchHtml = await res.text();

  var postMatch = searchHtml.match(/href=["'](https?:\/\/[^"']*faselhd[^"']+\/[^"']+)["']/i);
  if (!postMatch) return [];
  var targetUrl = postMatch[1];

  var pageRes = await fetch(targetUrl, { headers: { "Referer": base + "/" } });
  if (!pageRes.ok) return [];
  var pageHtml = await pageRes.text();

  var found = extractFromHtml(pageHtml, targetUrl, "FaselHD");
  if (found.length > 0) return found;
  return [{ url: targetUrl, label: "FaselHD", referer: base + "/", isDirectStream: false }];
}
