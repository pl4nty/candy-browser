package dev.sk2andy.materialbrowser.reader

import org.json.JSONArray
import org.json.JSONObject

object ReaderExtractionScript {
    val javascript: String = """
        (() => {
          const pageRoot = document.body;
          const visibleText = (pageRoot?.innerText || '')
            .replace(/[\u0000-\u001f\u007f]+/g, ' ')
            .replace(/\s+/g, ' ')
            .trim()
            .slice(0, 2000);
          const hasVisibleContent = (() => {
            if (!pageRoot) return false;
            if (visibleText) return true;
            return Array.from(
              pageRoot.querySelectorAll('img,svg,canvas,video,iframe,object,embed')
            ).some(node => {
              if (node.id === 'gt-nvframe' || node.closest('#gt-nvframe,[hidden],[aria-hidden="true"]')) return false;
              const style = getComputedStyle(node);
              if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0' || style.contentVisibility === 'hidden') return false;
              const rect = node.getBoundingClientRect();
              return rect.width >= 32 && rect.height >= 32 && rect.width * rect.height >= 4096;
            });
          })();
          const textLength = node => (node.textContent || '').replace(/\s+/g, ' ').trim().length;
          const divParagraphs = Array.from(document.querySelectorAll('p')).some(node => textLength(node) >= 80) ? [] :
            Array.from(document.querySelectorAll('div')).filter(node =>
              !node.querySelector('div,p,ul,ol,table,blockquote,pre') && textLength(node) >= 80
            );
          const usesDivParagraphs = divParagraphs.length > 0;
          const selectDivSource = () => {
            const fallback = document.querySelector('main') || document.body;
            const size = root => divParagraphs.reduce((sum, node) => sum + (root.contains(node) ? textLength(node) : 0), 0);
            const [best] = Array.from(document.querySelectorAll('article'), node => ({node, size: size(node)}))
              .sort((left, right) => right.size - left.size);
            return best && best.size * 2 >= size(document.body) ? best.node :
              size(fallback) * 2 >= size(document.body) ? fallback : document.body;
          };
          const source = usesDivParagraphs ? selectDivSource() :
            document.querySelector('article') || document.querySelector('main') || document.body;
          if (!source) {
            return JSON.stringify({error: 'missing-root', hasVisibleContent, visibleText});
          }
          const isHidden = node => {
            const style = getComputedStyle(node);
            return node.matches('[hidden],[aria-hidden="true"]') || style.display === 'none' ||
              style.visibility === 'hidden' || style.visibility === 'collapse' ||
              style.opacity === '0' || style.contentVisibility === 'hidden';
          };
          const root = source.cloneNode(true);
          const originals = [source, ...source.querySelectorAll('*')];
          const copies = [root, ...root.querySelectorAll('*')];
          const inlineDivs = new Set();
          originals.forEach((node, index) => {
            if (usesDivParagraphs && node.tagName === 'DIV' && getComputedStyle(node).display.startsWith('inline')) {
              inlineDivs.add(copies[index]);
            }
            if (!isHidden(node)) return;
            copies[index].replaceChildren();
            copies[index].remove();
          });
          for (let ancestor = source.parentElement; ancestor; ancestor = ancestor.parentElement) {
            if (isHidden(ancestor)) {
              root.replaceChildren();
              break;
            }
          }
          root.querySelectorAll('script,style,noscript,template,iframe,object,embed,canvas,svg,form,input,button,nav,aside,footer,video,audio').forEach(node => node.remove());
          const clean = value => (value || '').replace(/[\u0000-\u001f\u007f]+/g, ' ').replace(/\s+/g, ' ').trim();
          const blocks = [];
          let totalChars = 0;
          let totalLinks = 0;
          const appendBlock = ({node, text: rawText, anchors}) => {
            if (blocks.length >= 600 || totalChars >= 500000) return;
            const text = clean(rawText).slice(0, Math.min(12000, 500000 - totalChars));
            if (!text || text.length < 2) return;
            const tag = node.tagName.toLowerCase();
            const kind = tag.startsWith('h') ? 'heading' : tag === 'blockquote' ? 'quote' : tag === 'li' || tag === 'div' && node.closest('li') ? 'listitem' : 'paragraph';
            const links = Array.from(anchors).slice(0, Math.min(40, 500 - totalLinks)).map(anchor => ({
              label: clean(anchor.innerText || anchor.textContent),
              url: anchor.href
            }));
            blocks.push({kind, level: kind === 'heading' ? Number(tag.substring(1)) : 0, text, links});
            totalChars += text.length;
            totalLinks += links.length;
          };
          const blockFor = element => {
            if (!usesDivParagraphs) return element.closest('h1,h2,h3,h4,h5,h6,p,blockquote,li');
            const heading = element.closest('h1,h2,h3,h4,h5,h6');
            if (heading) return heading;
            let block = element.closest('p,blockquote,li,div');
            while (block && inlineDivs.has(block)) block = block.parentElement?.closest('p,blockquote,li,div');
            return block;
          };
          const runs = [];
          const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
          let textNode;
          let run;
          while ((textNode = walker.nextNode())) {
            if (textNode.nodeType === 1 && textNode.tagName !== 'BR') continue;
            const node = textNode.parentElement && blockFor(textNode.parentElement);
            if (!node) continue;
            if (run?.node !== node) {
              run = {node, text: '', linkedChars: 0, anchors: new Set()};
              runs.push(run);
            }
            run.text += textNode.nodeType === 3 ? textNode.textContent : ' ';
            const anchor = textNode.parentElement.closest('a[href]');
            if (anchor) {
              run.anchors.add(anchor);
              run.linkedChars += textNode.textContent.trim().length;
            }
          }
          const selectDivRuns = () => {
            const candidates = runs.filter(({node, text}) => text.trim() && !node.closest('figure,figcaption'));
            const isHeading = ({node}) => /^H[1-6]$/.test(node.tagName);
            const isLinkList = ({text, linkedChars}) => linkedChars * 2 >= text.trim().length;
            const isBody = candidate => !isHeading(candidate) && !isLinkList(candidate) && candidate.text.trim().length >= 80;
            const bodyParents = new Set(candidates.filter(isBody).flatMap(({node}) => [node, node.parentElement]));
            const kept = candidates.filter(({node}) =>
              node.tagName !== 'DIV' || node.closest('li,blockquote') ||
                bodyParents.has(node) || bodyParents.has(node.parentElement)
            );
            const first = kept.findIndex(isBody);
            const last = kept.findLastIndex(isBody);
            return kept.filter((candidate, index) =>
              candidate.node.tagName === 'H1' ||
                (index >= first || !isLinkList(candidate)) &&
                (index <= last || !isLinkList(candidate) && !isHeading(candidate))
            );
          };
          (usesDivParagraphs ? selectDivRuns() : runs).forEach(appendBlock);
          return JSON.stringify({
            title: clean(document.querySelector('meta[property="og:title"]')?.content) || clean(document.title),
            siteName: clean(document.querySelector('meta[property="og:site_name"]')?.content) || clean(location.hostname),
            sourceUrl: location.href,
            hasVisibleContent,
            visibleText,
            blocks
          });
        })()
    """.trimIndent()
}

object ReaderExtractionParser {
    fun parse(webViewResult: String?): ReaderExtractionResult {
        val jsonText = decodeJavascriptString(webViewResult)
            ?: return ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        return parseJson(jsonText)
    }

    internal fun parseJson(jsonText: String?): ReaderExtractionResult {
        val boundedJson = jsonText
            ?.takeIf { value -> value.length <= MAX_JSON_CHARS }
            ?: return ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        return runCatching {
            val root = JSONObject(boundedJson)
            if (root.has("error")) {
                return@runCatching ReaderExtractionResult.Failure(
                    ReaderExtractionFailure.EmptyArticle,
                )
            }
            val rawBlocks = root.optJSONArray("blocks") ?: JSONArray()
            val blocks = buildList {
                for (index in 0 until minOf(rawBlocks.length(), ReaderExtractionContract.MAX_BLOCKS)) {
                    val block = rawBlocks.optJSONObject(index) ?: continue
                    val rawLinks = block.optJSONArray("links") ?: JSONArray()
                    val links = buildList {
                        for (linkIndex in 0 until minOf(rawLinks.length(), 40)) {
                            val link = rawLinks.optJSONObject(linkIndex) ?: continue
                            add(
                                ReaderExtractionLink(
                                    label = link.optionalString("label"),
                                    url = link.optionalString("url"),
                                ),
                            )
                        }
                    }
                    add(
                        ReaderExtractionBlock(
                            kind = block.optionalString("kind"),
                            text = block.optionalString("text"),
                            level = block.optInt("level", 0),
                            links = links,
                        ),
                    )
                }
            }
            ReaderExtractionContract.sanitize(
                ReaderExtractionPayload(
                    title = root.optionalString("title"),
                    sourceUrl = root.optionalString("sourceUrl"),
                    siteName = root.optionalString("siteName"),
                    blocks = blocks,
                ),
            )
        }.getOrElse {
            ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        }
    }

    private fun decodeJavascriptString(result: String?): String? {
        val value = result?.takeIf { it != "null" && it.length <= MAX_JSON_CHARS } ?: return null
        return runCatching { JSONArray("[$value]").getString(0) }.getOrNull()
    }

    private fun JSONObject.optionalString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    private const val MAX_JSON_CHARS = 2_000_000
}
