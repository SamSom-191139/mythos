// @id vixsrc
// @name VixSrc
// @version 1.0.0
// @category ALL

async function getStreams(media) {
  var base = "https://vixsrc.to";
  var pageUrl = media.type === "TV"
    ? base + "/tv/" + media.tmdbId + "/" + media.season + "/" + media.episode
    : base + "/movie/" + media.tmdbId;
  return [{
    url: pageUrl,
    label: "VixSrc",
    referer: base + "/",
    isDirectStream: false
  }];
}
