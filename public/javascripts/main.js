/*
 * MAWA live search (Delivery 2).
 *
 * Opens one WebSocket to the server (one UserActor per page), sends the
 * hashtag the user searches for, and shows the posts the server pushes:
 * the first message of a search replaces the list (the 10 latest posts),
 * later messages add the new posts at the top. No polling: the page only
 * reacts to what the server sends.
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
		}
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
		emptyBox.textContent = "No posts for #" + currentTag
			+ " yet. New posts will appear here as soon as they are published.";
		emptyBox.hidden = list.children.length > 0;
		setStatus("Live · " + list.children.length
			+ (list.children.length === 1 ? " post" : " posts"), true);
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

		const head = el("header", "post-head");
		const name = post.displayName || post.acct || "?";
		const avatar = el("span", "post-avatar avatar-" + avatarIndex(post.acct || ""),
			name.charAt(0));
		avatar.setAttribute("aria-hidden", "true");
		const who = el("div");
		who.append(el("div", "post-author", name), el("div", "post-acct", "@" + post.acct));
		head.append(avatar, who);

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
		emptyBox.hidden = true;
		setStatus("Loading the latest posts…", false);
		history.replaceState(null, "", "?hashtag=" + encodeURIComponent(tag));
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
