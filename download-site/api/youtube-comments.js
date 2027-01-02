const YOUTUBE_API = "https://www.googleapis.com/youtube/v3/commentThreads";
const VIDEO_ID_PATTERN = /^[A-Za-z0-9_-]{11}$/;

module.exports = async function handler(req, res) {
  res.setHeader("Cache-Control", "no-store");
  res.setHeader("X-Content-Type-Options", "nosniff");

  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return res.status(405).json({ error: "method_not_allowed" });
  }

  const apiKey = process.env.YOUTUBE_API_KEY;
  if (!apiKey) {
    return res.status(503).json({
      error: "youtube_api_not_configured",
      message: "YOUTUBE_API_KEY is not configured on the server.",
    });
  }

  const forwarded = req.headers["x-forwarded-for"];
  const clientIp = (Array.isArray(forwarded) ? forwarded[0] : String(forwarded || "unknown").split(",")[0]).trim();
  const now = Date.now();
  const bucket = globalThis.__marsedYoutubeRateLimit || (globalThis.__marsedYoutubeRateLimit = new Map());
  const recent = (bucket.get(clientIp) || []).filter((time) => now - time < 60_000);
  if (recent.length >= 15) {
    return res.status(429).json({ error: "rate_limited", message: "Too many requests. Try again shortly." });
  }
  recent.push(now);
  bucket.set(clientIp, recent);

  const videoId = typeof req.body?.videoId === "string" ? req.body.videoId.trim() : "";
  if (!VIDEO_ID_PATTERN.test(videoId)) {
    return res.status(400).json({ error: "invalid_video_id" });
  }

  const url = new URL(YOUTUBE_API);
  url.searchParams.set("part", "snippet");
  url.searchParams.set("videoId", videoId);
  url.searchParams.set("maxResults", "100");
  url.searchParams.set("order", "relevance");
  url.searchParams.set("textFormat", "plainText");
  url.searchParams.set("key", apiKey);

  try {
    const response = await fetch(url, {
      method: "GET",
      headers: { Accept: "application/json" },
      signal: AbortSignal.timeout(12000),
    });
    const payload = await response.json().catch(() => ({}));

    if (!response.ok) {
      const reason = payload?.error?.errors?.[0]?.reason || "youtube_api_error";
      const status = response.status === 403 ? 403 : response.status === 404 ? 404 : 502;
      return res.status(status).json({
        error: reason,
        message: reason === "commentsDisabled"
          ? "Comments are disabled for this video."
          : reason === "quotaExceeded"
            ? "YouTube Data API quota has been exceeded."
            : "YouTube could not return comments for this video.",
      });
    }

    const comments = (Array.isArray(payload.items) ? payload.items : [])
      .map((item) => {
        const snippet = item?.snippet?.topLevelComment?.snippet || {};
        const text = typeof snippet.textDisplay === "string" ? snippet.textDisplay.trim() : "";
        if (!text) return null;
        return {
          author: String(snippet.authorDisplayName || "").slice(0, 120),
          text: text.slice(0, 1200),
          publishedAt: String(snippet.publishedAt || ""),
          likeCount: Number.isFinite(Number(snippet.likeCount)) ? Number(snippet.likeCount) : 0,
          replyCount: Number.isFinite(Number(item?.snippet?.totalReplyCount))
            ? Number(item.snippet.totalReplyCount)
            : 0,
        };
      })
      .filter(Boolean);

    return res.status(200).json({
      videoId,
      totalResults: Number(payload.pageInfo?.totalResults || comments.length),
      returnedCount: comments.length,
      comments,
      nextPageAvailable: Boolean(payload.nextPageToken),
      source: "YouTube Data API v3 commentThreads.list",
    });
  } catch (error) {
    return res.status(502).json({
      error: "youtube_request_failed",
      message: "Could not reach YouTube Data API.",
    });
  }
}
