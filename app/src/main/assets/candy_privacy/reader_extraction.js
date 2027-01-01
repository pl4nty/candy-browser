(() => {
  const clean = (value, maxLength) => (value || "").replace(/[\u0000-\u001f\u007f]+/g, " ")
    .replace(/\s+/g, " ").trim().slice(0, maxLength);
  const visibleText = clean(document.body?.innerText, 2000);
  const isHidden = (node) => {
    const style = getComputedStyle(node);
    return node.matches('[hidden],[aria-hidden="true"]') || style.display === "none" ||
      style.visibility === "hidden" || style.visibility === "collapse" ||
      style.opacity === "0" || style.contentVisibility === "hidden";
  };
  const hasVisibleContent = (() => {
    if (!document.body) return false;
    if (visibleText) return true;
    return Array.from(
      document.body.querySelectorAll("img,svg,canvas,video,iframe,object,embed"),
    ).some((node) => {
      if (
        node.id === "gt-nvframe" ||
        node.closest('#gt-nvframe,[hidden],[aria-hidden="true"]')
      ) return false;
      const style = getComputedStyle(node);
      if (
        style.display === "none" ||
        style.visibility === "hidden" ||
        style.opacity === "0" ||
        style.contentVisibility === "hidden"
      ) return false;
      const rect = node.getBoundingClientRect();
      return rect.width >= 32 && rect.height >= 32 && rect.width * rect.height >= 4096;
    });
  })();
  if (!document.body) return { error: "missing-root", hasVisibleContent, visibleText };
  const page = document.cloneNode(true);
  const originals = [document.body, ...document.body.querySelectorAll("*")];
  const copies = [page.body, ...page.body.querySelectorAll("*")];
  originals.forEach((node, index) => {
    if (node.matches("a[href]")) copies[index].setAttribute("href", node.href);
    if (!isHidden(node)) return;
    copies[index].replaceChildren();
    if (index > 0) copies[index].remove();
  });
  page.querySelectorAll("svg").forEach((node) => node.remove());
  const root = (() => {
    try {
      // A neutral URL keeps Defuddle's site-specific extractors out.
      const article = new Defuddle(page, { url: "about:blank", removeImages: true }).parse();
      return new DOMParser().parseFromString(article.content, "text/html").body;
    } catch (_) {
      // System WebView enforces the page's Trusted Types on Defuddle's HTML parsing.
      page.querySelectorAll("script,style,noscript,template,iframe,object,embed,canvas,form,input,button,nav,aside,footer,video,audio").forEach((node) => node.remove());
      return page.querySelector("article") || page.querySelector("main") || page.body;
    }
  })();
  const blocks = [];
  let totalChars = 0;
  let totalLinks = 0;
  const appendBlock = ({ node, text: rawText, anchors }) => {
    if (blocks.length >= 600 || totalChars >= 500000) return;
    const text = clean(rawText, Math.min(12000, 500000 - totalChars));
    if (!text || text.length < 2) return;
    const tag = node.tagName.toLowerCase();
    const kind = tag.startsWith("h") ? "heading" : tag === "blockquote" ? "quote" :
      tag === "li" ? "listitem" : "paragraph";
    const links = Array.from(anchors)
      .slice(0, Math.min(40, 500 - totalLinks)).map((anchor) => ({
        label: clean(anchor.textContent, 300),
        url: anchor.href.slice(0, 2048),
      }));
    blocks.push({
      kind,
      level: kind === "heading" ? Number(tag.substring(1)) : 0,
      text,
      links,
    });
    totalChars += text.length;
    totalLinks += links.length;
  };
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
  let textNode;
  let run;
  while ((textNode = walker.nextNode())) {
    if (textNode.nodeType === 1 && textNode.tagName !== "BR") continue;
    const node = textNode.parentElement.closest("h1,h2,h3,h4,h5,h6,p,blockquote,li");
    if (!node) continue;
    if (run?.node !== node) {
      if (run) appendBlock(run);
      if (blocks.length >= 600 || totalChars >= 500000) {
        run = null;
        break;
      }
      run = { node, text: "", anchors: new Set() };
    }
    run.text += textNode.nodeType === 3 ? textNode.textContent : " ";
    const anchor = textNode.parentElement.closest("a[href]");
    if (anchor) run.anchors.add(anchor);
  }
  if (run) appendBlock(run);
  return {
    title: clean(document.querySelector('meta[property="og:title"]')?.content, 500) ||
      clean(document.title, 500),
    siteName: clean(document.querySelector('meta[property="og:site_name"]')?.content, 200) ||
      clean(location.hostname, 200),
    sourceUrl: location.href.slice(0, 2048),
    hasVisibleContent,
    visibleText,
    blocks,
  };
})()
