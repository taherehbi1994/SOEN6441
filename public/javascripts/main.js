/*
 * MAWA live search (Delivery 2).
 *
 * Opens one WebSocket to the server (one UserActor per page), sends the
 * hashtag the user searches for, and shows the posts the server pushes:
 * the first message of a search replaces the list (the 10 latest posts),
 * later messages add the new posts at the top. After each update the server
 * also sends the analysis of the posts of the search: the average readability
 * and the overall and per-post sentiment are shown above the posts, and the
 * author ranking has its own live page (/live/authors, second part of this
 * file). No polling: the pages only react to what the server sends.
 *
 * @author Amr Abdalla
 */
(function () {
	"use strict";

	const feed = document.getElementById("live-feed");
	if (!feed) {
		return; // only the home page has a live feed
	}

	const form = document.getElementById("search-form");
	const input = form.querySelector("input[name=hashtag]");
	const errorBox = document.getElementById("search-error");
	const tagLabel = document.getElementById("live-tag");
	const status = document.getElementById("live-status");
	const emptyBox = document.getElementById("live-empty");
	const list = document.getElementById("live-list");
	const analysisBox = document.getElementById("live-analysis");
	const readabilityPill = document.getElementById("live-readability");
	const sentimentPill = document.getElementById("live-sentiment");
	const authorsLink = document.getElementById("live-authors-link");
	const olderBox = document.getElementById("live-older");
	const olderLink = document.getElementById("live-older-link");

	const wsUrl = (location.protocol === "https:" ? "wss://" : "ws://")
		+ location.host + feed.dataset.wsPath;

	/** The socket; replaced when it reconnects. */
	let socket = null;
	/** Delay before the next reconnection attempt, in ms (doubles up to 30 s). */
	let retryDelay = 1000;
	/** The hashtag being followed, as the server names it (no '#', trimmed). */
	let currentTag = null;
	/** True until the first answer of the current search has arrived. */
	let waitingForFirst = false;
	/** Ids of the posts on the page, so a post is never shown twice. */
	const shownIds = new Set();
	/** Latest sentiment of each post, by post id. */
	let sentimentById = {};

	/**
	 * Same cleaning as HashtagValidator.sanitize on the server, so the
	 * hashtag in the server's answers can be compared with ours.
	 */
	function sanitize(raw) {
		const trimmed = (raw || "").trim();
		return trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
	}

	/** Opens the WebSocket and re-sends the current search after a reconnect. */
	function connect() {
		socket = new WebSocket(wsUrl);
		socket.onopen = function () {
			retryDelay = 1000;
			if (currentTag) {
				sendSearch(currentTag); // the new UserActor knows nothing yet
			}
		};
		socket.onmessage = function (event) {
			handleMessage(JSON.parse(event.data));
		};
		socket.onclose = function () {
			setStatus("Connection lost, reconnecting…", false);
			setTimeout(connect, retryDelay);
			retryDelay = Math.min(retryDelay * 2, 30000);
		};
	}

	/** Asks the server to follow a hashtag. */
	function sendSearch(tag) {
		waitingForFirst = true;
		if (socket && socket.readyState === WebSocket.OPEN) {
			socket.send(JSON.stringify({ hashtag: tag }));
		}
		// otherwise onopen sends it as soon as the socket is open
	}

	/** Dispatches a message from the server on its "type". */
	function handleMessage(message) {
		if (message.type === "posts") {
			showPosts(message);
		} else if (message.type === "error") {
			showError(message.message);
			if (message.live === false) {
				setStatus("Live updates stopped", false);
			}
		} else if (message.hashtag === currentTag) {
			if (message.type === "readability") {
				showReadability(message);
			} else if (message.type === "sentiment") {
				showSentiment(message);
			}
			// "authors" is shown by the live authors page, not here
		}
	}

	/** Shows the average readability of the posts of the search. */
	function showReadability(message) {
		readabilityPill.textContent = "Avg. reading ease "
			+ message.readingEase.toFixed(1) + " · Grade "
			+ message.gradeLevel.toFixed(1);
		readabilityPill.hidden = false;
		analysisBox.hidden = false;
	}

	/** Shows the overall sentiment, and the sentiment of each post. */
	function showSentiment(message) {
		fillSentiment(sentimentPill, message.overall);
		sentimentPill.hidden = false;
		analysisBox.hidden = false;
		sentimentById = message.posts;
		list.querySelectorAll(".post-card").forEach(function (card) {
			applyPostSentiment(card);
		});
	}

	/** Fills a sentiment pill: emoji, label and emoticon, in its colour. */
	function fillSentiment(pill, sentiment) {
		pill.replaceChildren(el("span", "sentiment-emoji", sentiment.emoji),
			el("span", "sentiment-label", sentiment.label),
			el("span", "sentiment-emoticon", sentiment.emoticon));
		pill.title = "Sentiment: " + sentiment.label;
		pill.style.color = sentiment.color;
		pill.style.borderColor = sentiment.color;
		pill.style.backgroundColor = sentiment.color + "15";
	}

	/** Shows the sentiment of one post card, once it is known. */
	function applyPostSentiment(card) {
		const sentiment = sentimentById[card.dataset.id];
		const pill = card.querySelector(".post-sentiment");
		if (sentiment) {
			fillSentiment(pill, sentiment);
			pill.hidden = false;
		}
	}

	/** Hides the analysis of the previous search. */
	function resetAnalysis() {
		analysisBox.hidden = true;
		readabilityPill.hidden = true;
		sentimentPill.hidden = true;
		sentimentById = {};
	}

	/** Shows the posts of the current search; ignores those of older searches. */
	function showPosts(message) {
		if (message.hashtag !== currentTag) {
			return;
		}
		if (waitingForFirst) {
			waitingForFirst = false;
			list.replaceChildren();
			shownIds.clear();
			message.posts.forEach(function (post) {
				addPost(post, false, false);
			});
		} else {
			// newest first: add from the oldest so the newest ends on top
			message.posts.slice().reverse().forEach(function (post) {
				addPost(post, true, true);
			});
		}
		showOlderLink();
		emptyBox.textContent = "No posts for #" + currentTag
			+ " yet. New posts will appear here as soon as they are published.";
		emptyBox.hidden = list.children.length > 0;
		setStatus("Live · " + list.children.length
			+ (list.children.length === 1 ? " post" : " posts"), true);
	}

	/**
	 * Points the "Older posts" link to the Delivery 1 results page, starting
	 * just after the oldest post shown (the last one in the list), so the
	 * user can go on with Next and Previous from there.
	 */
	function showOlderLink() {
		const oldest = list.lastElementChild;
		olderBox.hidden = !oldest;
		if (oldest) {
			olderLink.href = "/hashtag?hashtag=" + encodeURIComponent(currentTag)
				+ "&max_id=" + encodeURIComponent(oldest.dataset.id);
		}
	}

	/** Adds one post card at the bottom, or at the top for a new post. */
	function addPost(post, atTop, highlight) {
		if (shownIds.has(post.id)) {
			return;
		}
		shownIds.add(post.id);
		const card = buildCard(post);
		if (highlight) {
			card.classList.add("post-new");
		}
		if (atTop) {
			list.prepend(card);
		} else {
			list.append(card);
		}
	}

	/**
	 * Builds a post card with the same classes as results.scala.html. All
	 * text is set with textContent, so a post cannot inject HTML or scripts.
	 */
	function buildCard(post) {
		const card = el("li", "post-card");
		card.dataset.id = post.id;

		const head = el("header", "post-head");
		const name = post.displayName || post.acct || "?";
		const avatar = el("span", "post-avatar avatar-" + avatarIndex(post.acct || ""),
			name.charAt(0));
		avatar.setAttribute("aria-hidden", "true");
		const who = el("div");
		who.append(el("div", "post-author", name), el("div", "post-acct", "@" + post.acct));
		const sentiment = el("span", "sentiment-pill post-sentiment");
		sentiment.hidden = true;
		head.append(avatar, who, sentiment);

		const text = el("p", "post-text", post.content);

		const foot = el("footer", "post-foot");
		if (post.createdAt) {
			const time = el("time", null, formatDate(post.createdAt));
			time.dateTime = post.createdAt;
			foot.append(time);
		}
		if (post.language) {
			foot.append(el("span", "post-badge", post.language));
		}
		foot.append(el("span", "post-badge post-badge-visibility", post.visibility));
		foot.append(link("/post?hashtag=" + encodeURIComponent(currentTag)
			+ "&id=" + encodeURIComponent(post.id), "Readability", false));
		if (post.url) {
			foot.append(link(post.url, "View on Mastodon", true));
		}

		card.append(head, text, foot);
		applyPostSentiment(card);
		return card;
	}

	/** Creates an element with an optional class and text. */
	function el(tag, className, text) {
		const node = document.createElement(tag);
		if (className) {
			node.className = className;
		}
		if (text !== undefined && text !== null) {
			node.textContent = text;
		}
		return node;
	}

	/** Creates a post link; external links open in a new tab. */
	function link(href, text, external) {
		const a = el("a", "post-link", text);
		a.href = href;
		if (external) {
			a.target = "_blank";
			a.rel = "noopener";
		}
		return a;
	}

	/**
	 * Same avatar colour as the server-side pages:
	 * Math.floorMod(acct.hashCode(), 6), with Java's String.hashCode.
	 */
	function avatarIndex(acct) {
		let hash = 0;
		for (let i = 0; i < acct.length; i++) {
			hash = (31 * hash + acct.charCodeAt(i)) | 0;
		}
		return ((hash % 6) + 6) % 6;
	}

	/** Formats a date like the server-side pages: "Dec 3, 2026 at 07:00". */
	function formatDate(iso) {
		const date = new Date(iso);
		const month = date.toLocaleString("en-US", { month: "short" });
		const pad = function (n) { return String(n).padStart(2, "0"); };
		return month + " " + date.getDate() + ", " + date.getFullYear()
			+ " at " + pad(date.getHours()) + ":" + pad(date.getMinutes());
	}

	/** Updates the status line under the title. */
	function setStatus(text, live) {
		status.textContent = text;
		feed.classList.toggle("is-live", live);
	}

	/** Shows an error from the server (for example an invalid hashtag). */
	function showError(text) {
		errorBox.textContent = text;
		errorBox.hidden = false;
	}

	/** Starts a new live search for a hashtag. */
	function startSearch(raw) {
		const tag = sanitize(raw);
		errorBox.hidden = true;
		if (!/^[A-Za-z0-9_]+$/.test(tag)) {
			// The server answers with its error message and keeps the current
			// search running, so the page keeps showing it too.
			if (socket && socket.readyState === WebSocket.OPEN) {
				socket.send(JSON.stringify({ hashtag: tag }));
			} else {
				showError("Invalid hashtag format. Only alphanumeric characters allowed.");
			}
			return;
		}
		currentTag = tag;
		feed.hidden = false;
		tagLabel.textContent = "#" + tag;
		list.replaceChildren();
		shownIds.clear();
		resetAnalysis();
		olderBox.hidden = true;
		emptyBox.hidden = true;
		setStatus("Loading the latest posts…", false);
		history.replaceState(null, "", "?hashtag=" + encodeURIComponent(tag));
		authorsLink.href = "/live/authors?hashtag=" + encodeURIComponent(tag);
		sendSearch(tag);
	}

	form.addEventListener("submit", function (event) {
		event.preventDefault(); // no page reload: the search goes over the WebSocket
		startSearch(input.value);
	});

	connect();

	// A refresh (or a link such as /?hashtag=java) restarts that search.
	const initial = new URLSearchParams(location.search).get("hashtag");
	if (initial) {
		input.value = initial;
		startSearch(initial);
	}
})();


/*
 * MAWA live author ranking page (Delivery 2).
 *
 * Opens its own WebSocket (so its own UserActor), follows the hashtag of the
 * page, and shows the ranking that the AuthorAnalyzerActor computes for the
 * posts of the search, again after each update. The other messages of the
 * server (posts, readability, sentiment) are not shown on this page.
 *
 * @author Amr Abdalla
 */
(function () {
	"use strict";

	const page = document.getElementById("live-authors-page");
	if (!page) {
		return; // only the live authors page has a ranking
	}

	const tag = page.dataset.hashtag;
	const status = document.getElementById("live-status");
	const errorBox = document.getElementById("search-error");
	const emptyBox = document.getElementById("live-empty");
	const list = document.getElementById("live-authors-list");

	const wsUrl = (location.protocol === "https:" ? "wss://" : "ws://")
		+ location.host + page.dataset.wsPath;

	/** Delay before the next reconnection attempt, in ms (doubles up to 30 s). */
	let retryDelay = 1000;

	/** Opens the WebSocket and asks to follow the hashtag of the page. */
	function connect() {
		const socket = new WebSocket(wsUrl);
		socket.onopen = function () {
			retryDelay = 1000;
			socket.send(JSON.stringify({ hashtag: tag }));
		};
		socket.onmessage = function (event) {
			handleMessage(JSON.parse(event.data));
		};
		socket.onclose = function () {
			setStatus("Connection lost, reconnecting…", false);
			setTimeout(connect, retryDelay);
			retryDelay = Math.min(retryDelay * 2, 30000);
		};
	}

	/** Shows the ranking, the "no posts yet" message, or an error. */
	function handleMessage(message) {
		if (message.type === "authors" && message.hashtag === tag) {
			showAuthors(message.authors);
		} else if (message.type === "posts" && message.hashtag === tag
			&& list.children.length === 0 && message.posts.length === 0) {
			emptyBox.hidden = false;
			setStatus("Live · waiting for posts", true);
		} else if (message.type === "error") {
			errorBox.textContent = message.message;
			errorBox.hidden = false;
			if (message.live === false) {
				setStatus("Live updates stopped", false);
			}
		}
	}

	/** Replaces the ranking with the new one. */
	function showAuthors(authors) {
		const posts = authors.reduce(function (sum, author) {
			return sum + author.posts;
		}, 0);
		list.replaceChildren.apply(list, authors.map(buildRow));
		emptyBox.hidden = true;
		setStatus("Live · " + authors.length
			+ (authors.length === 1 ? " author" : " authors") + " of "
			+ posts + (posts === 1 ? " post" : " posts")
			+ ", ranked by number of posts", true);
	}

	/**
	 * Builds one row of the ranking, with the same markup as the Delivery 1
	 * authors page (authors.scala.html), so it looks the same.
	 */
	function buildRow(author) {
		const row = el("li", "post-card author-row" + (author.top ? " author-top" : ""));
		const name = author.displayName || author.acct || "?";
		const avatar = el("span", "post-avatar avatar-" + avatarIndex(author.acct || ""),
			name.charAt(0));
		avatar.setAttribute("aria-hidden", "true");
		const names = el("div", "author-names");
		names.append(el("div", "post-author", name),
			el("div", "post-acct", "@" + author.acct));
		row.append(avatar, names);
		if (author.top) {
			row.append(el("span", "post-badge author-top-badge", "Top contributor"));
		}
		const count = el("span", "author-count");
		count.append(el("span", "author-count-value", String(author.posts)),
			author.posts === 1 ? "post" : "posts");
		row.append(count);
		return row;
	}

	/** Creates an element with an optional class and text. */
	function el(tagName, className, text) {
		const node = document.createElement(tagName);
		if (className) {
			node.className = className;
		}
		if (text !== undefined && text !== null) {
			node.textContent = text;
		}
		return node;
	}

	/** Same avatar colour as the server-side pages (Java's String.hashCode). */
	function avatarIndex(acct) {
		let hash = 0;
		for (let i = 0; i < acct.length; i++) {
			hash = (31 * hash + acct.charCodeAt(i)) | 0;
		}
		return ((hash % 6) + 6) % 6;
	}

	/** Updates the status line under the title. */
	function setStatus(text, live) {
		status.textContent = text;
		page.classList.toggle("is-live", live);
	}

	connect();
})();
