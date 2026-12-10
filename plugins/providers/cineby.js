// @id cineby
// @name Cineby
// @version 1.0.0
// @category ALL

async function getStreams(media) {
  var base = "https://cineby.tech";
  var pageUrl = media.type === "TV"
    ? base + "/tv/" + media.tmdbId + "/" + media.season + "/" + media.episode
    : base + "/movie/" + media.tmdbId;
  return [{
    url: pageUrl,
    label: "Cineby",
    referer: base + "/",
    isDirectStream: false
  }];
}
