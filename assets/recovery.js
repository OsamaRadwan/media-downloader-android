(function (rule, command, offset) {
    "use strict";
    // This function is re-evaluated on the active document. No bridge, listeners, storage or timers.
    const inspect = () => {
    const stop = {stop:true}, wait = {waiting:true,reason:"root"};
    const attr = (n,k) => n && n.getAttribute(k) || "";
    const any = (n,...keys) => keys.map(k=>attr(n,k)).find(Boolean) || "";
    const positive = n => /^[1-9][0-9]{0,5}$/.test(String(n)) ? +n : 0;
    const abs = u => { try {
        if (!u || typeof u !== "string" || u.length > 8192) return "";
        const url = new URL(u,document.baseURI);
        return url.protocol === "https:" && !url.username && !url.password ? url.href : "";
    } catch (_) { return ""; }};
    const all = (n,s,limit) => {
        const list = n.querySelectorAll(s);
        if (list.length > limit) throw Error("limit");
        return Array.from(list);
    };
    const visible = n => {
        if (!n || n.closest("[hidden],[inert],[aria-hidden=true]")) return false;
        const s = getComputedStyle(n);
        return s.display !== "none" && s.visibility !== "hidden" && s.opacity !== "0" &&
            n.getClientRects().length !== 0;
    };
    const gate = "input[type=password],form[action*='/login'],[data-login-required=true]," +
        "[data-private=true],[data-captcha],[data-access-denied=true],iframe[src*=captcha],[data-rate-limited=true]";
    if (all(document,gate,20).some(visible) ||
        /^(log[ -]?in|sign[ -]?in|captcha|access denied|just a moment)\b/i.test(document.title.trim()))
        return {stop:true,reason:"access"};
    const originals=rule.originals.split(" ");
    const canon = all(document,"link[rel=canonical],meta[property='og:url']",6)
        .map(n=>abs(attr(n,"href") || attr(n,"content")));
    const owner = n => any(n,"data-story-id","data-post-id","data-shortcode","data-note-id","data-aweme-id",
        "data-video-id","data-pin-id","data-snap-id","data-mid","data-item-id") ||
        (n.tagName==="SHREDDIT-POST"?n.id:"");
    const same = x => !!x && (x===rule.id || x===rule.numeric || (rule.platform==="reddit" && x==="t3_"+rule.id));
    // Keep only direct, explicitly published player formats. Never interpret a protected
    // player, read cookies or infer a stream from an adjacent Short.
    if (rule.records && rule.builtin && !command && !rule.story && rule.platform==="youtube") {
        const p=window.ytInitialPlayerResponse, d=p&&p.videoDetails, s=p&&p.streamingData;
        if (p && p.playabilityStatus && p.playabilityStatus.status!=="OK")
            return {stop:true,reason:"access"};
        if (d && d.videoId) {
            if (!same(d.videoId) || d.isPrivate || d.isLive || d.isUpcoming || s&&s.licenseInfos) return stop;
            if (s && p.playabilityStatus) {
                const clean=list=>Array.isArray(list)?list.slice(0,100).filter(f=>f&&abs(f.url)&&
                    !f.signatureCipher&&!f.cipher&&!f.drmFamilies&&!f.licenseInfos&&!f.targetDurationSec)
                    .map(f=>{
                        const r={};
                        for(const key of ["url","mimeType","width","height","bitrate","itag","fps","audioChannels",
                            "audioTrack","audioQuality","approxDurationMs","qualityLabel"]) if (key in f) r[key]=f[key];
                        return r;
                    }):[];
                const formats=clean(s.formats),adaptiveFormats=clean(s.adaptiveFormats);
                if (!formats.length&&!adaptiveFormats.length) return {waiting:true,reason:"media"};
                const record={videoDetails:{videoId:d.videoId},playabilityStatus:{status:"OK"},
                    streamingData:{formats,adaptiveFormats}};
                if (JSON.stringify(record).length<=200000)
                    return {url:location.href,canon,owner:d.videoId,record};
                return stop;
            }
        }
    }
    // Some pages hydrate a selected post into JSON after the public HTML was read.
    // Use its exact ID, child list and owner together. Never scrape loose URLs or
    // send the outer page, unrelated records or account state to the download process.
    if (rule.records && rule.builtin && !command && !rule.story && ["instagram","threads"].includes(rule.platform)) {
        let budget=2097152, nodes=22000, record=null, conflict=false, access=false, errorPage=false;
        const visit=(obj,depth)=>{
            if (!obj || typeof obj!=="object" || depth>40 || --nodes<0 || conflict) return;
            if (obj.polarisRouteConfig && obj.polarisRouteConfig.pageID==="httpErrorPage" &&
                ["p","reel","tv"].some(kind=>obj.url==="/"+kind+"/"+rule.id+"/")) errorPage=true;
            if (obj.code===rule.id && obj.media_type || obj.shortcode===rule.id && obj.edge_sidecar_to_children) {
                if (obj.is_private || obj.is_deleted || obj.is_age_restricted || obj.login_required ||
                    obj.user&&obj.user.is_private || obj.owner&&obj.owner.is_private) { access=true;return; }
                const modern=obj.code===rule.id, list=modern?obj.carousel_media:obj.edge_sidecar_to_children.edges;
                if (rule.platform==="instagram" && String(modern?obj.pk:obj.id)!==rule.numeric) {
                    conflict=true;return;
                }
                if (Array.isArray(list) && (!list.length || list.length>100 ||
                    obj.carousel_media_count && +obj.carousel_media_count!==list.length ||
                    rule.expected>1 && list.length!==rule.expected)) return;
                if (!Array.isArray(list) && (rule.platform!=="threads" || rule.expected>1 ||
                    obj.media_type===8 || !(obj.image_versions2||obj.video_versions))) return;
                if (record && JSON.stringify(record)!==JSON.stringify(obj)) conflict=true;
                else record=obj;
                return;
            }
            for (const key in obj) {
                if (nodes<0 || conflict) return;
                if (Object.prototype.hasOwnProperty.call(obj,key)) visit(obj[key],depth+1);
            }
        };
        const scripts=document.querySelectorAll("script[type='application/json']");
        for (let k=0;k<Math.min(160,scripts.length) && nodes>0;k++) {
            const text=scripts[k].textContent;
            if (!text || text.length>budget) continue;
            budget-=text.length;
            if (!text.includes(rule.id) && !text.includes("httpErrorPage")) continue;
            try {
                // Keep numeric media IDs precise on engines that expose the original number token.
                visit(JSON.parse(text,(key,v,token)=>typeof v==="number" && !Number.isSafeInteger(v) &&
                    token && token.source && /^\d+$/.test(token.source) ? token.source:v),0);
            } catch (_) {}
        }
        if (access) return {stop:true,reason:"access"};
        if (conflict) return stop;
        if (record && JSON.stringify(record).length<=196608)
            return {url:location.href,canon,owner:record.code||record.shortcode,record};
        if (errorPage && document.readyState==="complete" &&
            !document.querySelector("article,[role=article],main video,main picture,main figure,main img[srcset]"))
            return {waiting:true,reason:"unavailable"};
    }
    const roots = all(document,rule.root,80).filter(n=>visible(n)&&!n.closest(rule.omit));
    const exact = roots.filter(n=>same(owner(n)));
    let scope;
    if (exact.length) {
        // A nested player is not a second post when both declare exactly the same owner.
        scope = exact.find(n=>exact.every(e=>e===n||n.contains(e)));
        if (!scope) return stop;
    } else {
        if (rule.story) return roots.some(n=>owner(n)) ? stop : wait;
        let outer = roots.filter(n=>!roots.some(m=>m!==n&&m.contains(n)));
        if (!outer.length && canon.length) {
            outer=all(document,"main,[role=main]",12).filter(n=>visible(n)&&!n.closest(rule.omit)&&
                n.querySelector("figure,picture,[aria-roledescription=carousel],video"));
        }
        // A permalink in the item itself can disambiguate adjacent posts. A page title,
        // account name or visually prominent picture alone can never choose a post.
        if (outer.length>1 && canon.length) {
            const links=outer.filter(n=>!owner(n)&&all(n,"a[href]",96).some(a=>{
                const u=abs(attr(a,"href"));
                if (!u || a.closest(rule.omit) || !visible(a)) return false;
                return u.split(/[?#]/)[0].replace(/\/$/,"")===location.origin+location.pathname.replace(/\/$/,"") &&
                    !outer.some(other=>other!==n&&other.contains(a)) && a.closest(rule.root)===n;
            }));
            if (links.length===1) outer=links;
        }
        if (outer.length !== 1 || !canon.length) return outer.some(n=>owner(n)) ? stop : wait;
        scope = outer[0];
        if (owner(scope)) return stop;
    }
    if (rule.story && !same(attr(scope,"data-story-id"))) return stop;
    if (attr(scope,"itemid")) canon.push(abs(attr(scope,"itemid")));
    const belongs = n => {
        if (!scope.contains(n) || n.closest(rule.omit)) return false;
        for (let p=n;p && p!==scope;p=p.parentElement) {
            if (p.matches("article,[role=article],shreddit-post,[data-post-id],[data-story-id],[data-shortcode]") &&
                !same(owner(p))) return false;
        }
        return true;
    };
    // The empty-handle reference in some Threads headers is metadata only. An exact
    // in-post permalink (including the accepted username) supplies separate evidence.
    let postOwner=owner(scope);
    if (!postOwner && rule.platform==="threads" && !rule.story) {
        const here=location.origin+location.pathname.replace(/\/$/,"");
        if (all(scope,"a[href]",96).some(a=>belongs(a)&&visible(a)&&
            abs(attr(a,"href")).split(/[?#]/)[0].replace(/\/$/,"")===here)) postOwner=rule.id;
    }
    const controlSelector="button,[role=button],.swiper-button-next,.swiper-button-prev";
    const controls = q => all(scope,q,96).filter(n=>belongs(n)&&visible(n)&&
        !n.closest("a,form") && n.matches(controlSelector));
    const prev = controls(rule.prev), next = controls(rule.next);
    // A directional accessible name sometimes lives on an SVG or its title, not the button.
    for (const button of controls(controlSelector)) {
        if (prev.includes(button)||next.includes(button)) continue;
        const svg=button.querySelector("svg[aria-label],svg title");
        const name=(attr(button,"aria-label") || attr(svg,"aria-label") ||
            (svg&&svg.tagName.toLowerCase()==="title"&&svg.textContent) || "").trim();
        if (/^(?:next (?:photo|image|slide|item)|next|التالي|التالية|الصورة التالية)$/i.test(name)) next.push(button);
        if (/^(?:previous (?:photo|image|slide|item)|previous|السابق|السابقة|الصورة السابقة)$/i.test(name)) prev.push(button);
    }
    if (prev.length>1||next.length>1) return stop;
    // Keep the provider's structured original/link and numbered gallery contract in this same view.
    if (scope.tagName==="SHREDDIT-POST" && scope.id==="t3_"+rule.id && !command) {
        const read=k=>attr(scope,k);
        const card={location:location.origin+location.pathname,id:scope.id,permalink:read("permalink"),
            author:read("author"),account:read("author-id"),title:read("post-title"),date:read("created-timestamp"),
            type:read("post-type"),href:read("content-href")};
        const record={url:location.href,canon,owner:scope.id,card};
        if (card.type==="gallery") {
            const galleries=all(scope,"gallery-carousel[post-id]",8)
                .filter(n=>belongs(n)&&attr(n,"post-id")===scope.id);
            if(galleries.length>1) return stop;
            if(galleries.length===1) {
                const pages=all(galleries[0],"li[slot^=page-]",100).filter(belongs);
                const total=positive(any(galleries[0],"data-count","data-total","item-count")) || rule.expected;
                if (pages.length>1 && (total===pages.length || !total && galleries[0].matches(rule.last))) {
                    card.gallery=scope.id; card.pages=[];
                    for(const page of pages) {
                        const images=all(page,"img[src^='https://i.redd.it/']",10).filter(belongs);
                        const sizes=page.querySelector("img[width][height]");
                        if(images.length!==1) break;
                        card.pages.push({slot:attr(page,"slot"),original:images[0].src,
                            width:positive(attr(sizes,"width")),height:positive(attr(sizes,"height"))});
                    }
                    if(card.pages.length===pages.length) return record;
                }
            }
        } else if (["image","gif","video"].includes(card.type) && card.href) return record;
    }
    const disabled = n=>!!n&&(n.disabled||attr(n,"aria-disabled")==="true"||n.classList.contains("swiper-button-disabled"));
    wait.reason="position";
    const possible = all(scope,rule.slide,120).filter(n=>belongs(n) && !n.matches(".swiper-slide-duplicate"));
    let slides = possible.filter(n=>!possible.some(p=>p!==n&&p.contains(n)));
    let track=null, fullList=false, scrollable=false;
    // An unnumbered strip proves order only when its entire independent count is mounted.
    // Reject partial virtualization, spacer elements, a second plausible strip and gaps.
    if (!rule.story && rule.expected>1) {
        const strips=all(scope,"ul,ol,[role=list],[aria-roledescription=carousel]",64)
            .filter(n=>belongs(n)&&visible(n)&&n.children.length===rule.expected&&
                Array.from(n.children).every(e=>belongs(e)&&e.matches("li,[role=listitem],[aria-roledescription=slide]")&&
                    e.querySelector("picture img,img[src],img[srcset],img[data-src],img[data-srcset],video") &&
                    !e.matches("[aria-owns],.swiper-slide-duplicate")&&
                    (!e.hasAttribute("aria-setsize")||positive(attr(e,"aria-setsize"))===rule.expected)));
        if (strips.length>1) return stop;
        if (strips.length===1 && (!slides.length || slides.every(n=>n.parentElement===strips[0]))) {
            track=strips[0];
            slides=Array.from(track.children);
            if (slides.some((n,i)=>["aria-posinset","data-position","data-slide-index","data-swiper-slide-index"]
                .some(k=>n.hasAttribute(k)&&+attr(n,k)!==i+(k.indexOf("index")<0?1:0)))) return stop;
            fullList=true;
            scrollable=track.scrollWidth>track.clientWidth+4 && /^(auto|scroll)$/.test(getComputedStyle(track).overflowX);
        }
    }
    const active = slides.filter(n=>visible(n)&&n.matches(
        '[aria-current=true],[aria-selected=true],[data-active=true],[aria-hidden=false],.swiper-slide-active'));
    let item = scope;
    if (slides.length) {
        let shown = active.length ? active : slides.filter(visible);
        if (!active.length && shown.length>1 && fullList) {
            const clip=track.getBoundingClientRect();
            const visibleWidth=n=>{
                const r=n.getBoundingClientRect();
                if (!r.width || !r.height || !clip.width) return 0;
                return Math.max(0,Math.min(r.right,clip.right)-Math.max(r.left,clip.left))/Math.min(r.width,clip.width);
            };
            const dominant=shown.filter(n=>visibleWidth(n)>.85);
            if (dominant.length===1 && shown.every(n=>n===dominant[0]||visibleWidth(n)<.15)) shown=dominant;
        }
        if (shown.length!==1) return wait;
        item = shown[0];
    }
    wait.reason="loading";
    if ([item,scope].some(n=>attr(n,"aria-busy")==="true" || attr(n,"data-renditions-complete")==="false"))
        return wait;
    const index = n => {
        const zero = any(n,"data-swiper-slide-index","data-slide-index");
        const slot = /^page-([1-9]\d*)$/.exec(attr(n,"slot"));
        return positive(any(n,"aria-posinset","data-position")) ||
            (/^\d+$/.test(zero) ? +zero+1 : slot ? positive(slot[1]) : 0);
    };
    // An explicitly numbered active slide is also valid when the site omits its DOM index.
    // Do not infer the position from the order of mounted elements in a virtualized carousel.
    wait.reason="position";
    const digits=s=>s.replace(/[\u0660-\u0669\u06f0-\u06f9]/g,c=>String(c.charCodeAt(0)&15));
    const label = item!==scope && /^(?:(?:slide|photo|image|صورة|الشريحة)\s+)?([1-9]\d{0,2})\s*(?:\/|of|من)\s*([1-9]\d{0,2})$/i
        .exec(digits(attr(item,"aria-label").trim()));
    const totals = [positive(any(scope,"data-count","data-total","data-slide-count")),
        positive(any(item,"aria-setsize","data-total","data-count")),label?+label[2]:0,
        fullList?slides.length:0].filter(Boolean);
    if (new Set(totals).size>1) return stop;
    const known = totals[0]||0;
    const multi = !!(slides.length || prev.length || next.length || known>1 || rule.expected>1);
    const position = index(item)||index(scope)||(label?+label[1]:0)||(fullList?slides.indexOf(item)+1:!multi?1:0);
    if (fullList && position!==slides.indexOf(item)+1) return stop;
    if (label && position!==+label[1]) return stop;
    if (!position || position>100 || known>100) return wait;
    const child = any(item,"data-child-id","data-media-id","data-asset-key","data-slide-id");
    const first = position===1 && (disabled(prev[0]) || attr(item,"data-first-slide")==="true" ||
        attr(scope,"data-carousel-start")==="true" || !!index(item) || !!label || fullList || !multi);
    const last = !!disabled(next[0]) || item.matches(rule.last) || scope.matches(rule.last) ||
        all(scope,rule.last,5).some(n=>belongs(n)&&visible(n)) || (fullList && position===known) || !multi;
    if (rule.story && (known>1 || position!==1 || slides.length>1)) return stop;
    wait.reason="media";
    const skipped = n => !belongs(n) || n.matches("[data-poster],[data-thumbnail],[data-preview=true]") ||
        n.closest("button,nav,[role=navigation]") ||
        n.tagName==="IMG" && /(?:^|\b)(?:profile picture|avatar|profile photo|صورة الملف الشخصي)/i.test(attr(n,"alt")) ||
        n.closest("[data-advertisement],[data-preview-only=true]") || n.matches("img[role=presentation][width='1']");
    const matches = all(item,rule.media,64).filter(n=>n.matches("img,video")&&visible(n)&&!skipped(n));
    const playing = matches.filter(n=>n.tagName==="VIDEO");
    const main = matches.filter(n=>n.matches("[data-primary=true],[data-current=true],[itemprop=contentUrl]"));
    let candidates = main.length?main:matches;
    if (!main.length && playing.length===1 && matches.every(n=>n===playing[0]||
        abs(n.currentSrc||n.src)===abs(playing[0].poster) && !!playing[0].poster)) candidates=playing;
    if (candidates.length>1) return {waiting:true,reason:"ambiguous"};
    const el = candidates[0];
    if (el && (attr(el,"aria-busy")==="true" || attr(el,"data-renditions-complete")==="false")) return wait;
    const declared = el && el.closest("[data-child-id],[data-media-id],[data-slide-id]");
    const elementId = declared && item.contains(declared) && belongs(declared) ?
        any(declared,"data-child-id","data-media-id","data-slide-id") : "";
    if (child && elementId && child!==elementId) return stop;
    const id = child || elementId;
    const records = [];
    // Only structured values associated with this post and this item's ordinal are considered.
    const mediaRecord = (entry,postId,ordinal) => {
        if (!entry || typeof entry!=="object" || records.length>8) return;
        if (entry.position && +entry.position!==position) return;
        if (entry.postId && !same(String(entry.postId))) return;
        if (id && entry.identifier && String(entry.identifier)!==id) return;
        // A structured record in the same article may describe a recommendation. Bind it to the
        // exact live child, a verified parent and ordinal, or a resource on the active element.
        const byChild = !!id && String(entry.identifier||"")===id;
        const byPost = same(String(entry.postId||postId||"")) &&
            (!multi || +(entry.position||ordinal)===position);
        const source = abs(entry.contentUrl);
        const byUrl = el && source && [el.currentSrc, el.src, ...originals.map(k=>attr(el,k))].some(u=>abs(u)===source);
        if (!byChild && !byPost && !byUrl) return;
        if (entry.contentUrl && ["ImageObject","VideoObject"].includes(entry["@type"])) records.push(entry);
    };
    for (const script of all(item,"script[type='application/ld+json'],script[type='application/json'][data-media]",12)) {
        if (!belongs(script) || script.textContent.length>98304) continue;
        try {
            const d=JSON.parse(script.textContent);
            if (!d || typeof d!=="object") continue;
            if (d.postId && !same(String(d.postId))) continue;
            if (d.itemListElement && Array.isArray(d.itemListElement) && d.itemListElement.length<=100) {
                const selected=d.itemListElement.filter(v=>v && +v.position===position);
                if (selected.length>1) return stop;
                if (selected.length) mediaRecord(selected[0].item||selected[0],d.postId,position);
            } else mediaRecord(d);
        } catch (_) {}
    }
    const kind=attr(item,"data-kind");
    if (!el && !records.length && (!id || !["video","photo"].includes(kind))) return wait;
    const video = el ? el.tagName==="VIDEO" : records.length ? records[0]["@type"]==="VideoObject" : kind==="video";
    if (!video && (item.matches("[data-kind=video]") || scope.matches("[data-kind=video]") ||
        all(item,"video,[data-video-poster]",32).some(n=>belongs(n)&&visible(n)))) return wait;
    const sources = [], tracks = [];
    const asset = any(el,"data-asset-id","data-xpv-asset-id") || any(item,"data-asset-id","data-xpv-asset-id");
    const timeline = attr(el,"data-timeline")||attr(item,"data-timeline");
    const add=(url,w,h,node,role="media",mime="",record=null)=>{
        url=abs(url); if(!url||sources.length+tracks.length>=40)return;
        const key=attr(node,"data-asset-id") || (node===el||el&&el.contains(node)?asset:"");
        const clock=attr(node,"data-timeline") || (node===el||el&&el.contains(node)?timeline:"");
        if (asset && key && key!==asset || timeline && clock && clock!==timeline) return;
        const entry={url,w:positive(w),h:positive(h),key,clock,role,mime:mime.slice(0,80),
            rate:positive(attr(node,"data-bitrate"))};
        if (video && rule.platform==="tiktok" && role!=="audio") {
            const marked=value=>/^(1|true|yes)$/i.test(String(value).trim());
            if (record ? Object.keys(record).slice(0,64).some(k=>
                    /^(?:(?:has|is|with)?_?water_?mark(?:ed)?|wm)$/i.test(k) && marked(record[k])) :
                node && ["data-watermark","data-watermarked","data-has-watermark","data-is-watermarked",
                    "data-with-watermark","data-wm"].some(k=>marked(attr(node,k)))) entry.marked=true;
        }
        (role==="audio"?tracks:sources).push(entry);
    };
    let width=0,height=0,mpd="";
    if(el) {
        width=positive(video?el.videoWidth:el.naturalWidth)||positive(attr(el,"width"));
        height=positive(video?el.videoHeight:el.naturalHeight)||positive(attr(el,"height"));
        const variants=(n)=>{
            const w=any(n,"data-width","width"), h=any(n,"data-height","height");
            const role=n.matches("[data-video-only=true]")?"video":"media";
            const mime=attr(n,"type");
            for (const key of originals) add(attr(n,key),w,h,n,"original",mime);
            add(attr(n,"data-src"),w,h,n,role,mime);
            if (n!==el || !n.currentSrc || abs(n.src)!==abs(n.currentSrc)) add(attr(n,"src"),w,h,n,role,mime);
            if (n.currentSrc) add(n.currentSrc,width,height,n,role,mime);
            if(!video) {
                for (const set of [attr(n,"srcset"),attr(n,"data-srcset")]) if(set.length<=64000) for(const part of set.split(",",24)) {
                    const pair=part.trim().split(/\s+/);
                    if(pair[0]&&pair[1]&&/^\d+w$/.test(pair[1])) add(pair[0],parseInt(pair[1],10),0,n,"responsive");
                    else if(pair[0]&&pair[1]&&/^[\d.]+x$/.test(pair[1])) add(pair[0],0,0,n,"responsive");
                }
            }
        };
        variants(el);
        const parent=video?el:el.closest("picture");
        if(parent) for (const s of all(parent,"source",32)) {
            if(attr(s,"media")&&!matchMedia(attr(s,"media")).matches) continue;
            if(attr(s,"type").startsWith("audio/")) add(attr(s,"src"),0,0,s,"audio");
            else variants(s);
        }
        if(video) {
            for(const a of all(item,"audio[data-asset-id],audio source[data-asset-id]",12))
                if (belongs(a)) add(attr(a,"src")||a.currentSrc,0,0,a,"audio");
            if (attr(el,"data-audio-src") && asset && timeline) add(attr(el,"data-audio-src"),0,0,el,"audio");
            mpd=attr(el,"data-dash-manifest")||attr(item,"data-dash-manifest");
            if(mpd.length>98304) mpd="";
        }
    }
    for (const rec of records) {
        if ((rec["@type"]==="VideoObject")!==video) return stop;
        add(rec.contentUrl,rec.width,rec.height,el,"original",String(rec.encodingFormat||""),rec);
    }
    // Some lazy galleries give every child the same placeholder. It is neither a file
    // identity nor a usable rendition. Drop it only when another child visibly declares
    // the same src and this child has its own responsive or original file.
    if (fullList && !video && el && sources.length>1) {
        const shared=abs(attr(el,"src"));
        if (shared && sources.some(s=>s.url!==shared&&(s.role==="responsive"||s.role==="original")) &&
            slides.some(n=>n!==item&&all(n,"img[src]",12).some(i=>belongs(i)&&abs(attr(i,"src"))===shared))) {
            for (let i=sources.length-1;i>=0;i--) if (sources[i].url===shared) sources.splice(i,1);
        }
    }
    const result = {url:location.href,canon,owner:postOwner,id,position,count:known,first,last,
        video,width,height,asset,timeline,sources,tracks,mpd,one:!multi,
        playerReady:!!(video && el && el.readyState>=1 && el.currentSrc),
        sourceSilent:video && (attr(el,"data-has-audio")==="false"||attr(item,"data-has-audio")==="false"),
        complete:attr(item,"data-renditions-complete")==="true"||attr(el,"data-renditions-complete")==="true",
        prev:prev.length?!disabled(prev[0]):scrollable&&position>1,
        next:next.length?!disabled(next[0]):scrollable&&position<known};
    if (command) {
        const button=command.dir<0?prev[0]:next[0];
        if (rule.story || ![-1,1].includes(command.dir) || !button&&!scrollable ||
            disabled(button) || position!==command.from || id!==command.id ||
            location.href!==command.url || postOwner!==command.owner || video!==command.video ||
            JSON.stringify(canon)!==JSON.stringify(command.canon) ||
            (command.check&&!sources.some(s=>s.url===command.check))) return stop;
        if (button) button.click();
        else {
            const adjacent=slides[position-1+command.dir];
            if (!adjacent || adjacent.parentElement!==track || !visible(adjacent)) return stop;
            const offset=adjacent.getBoundingClientRect().left-item.getBoundingClientRect().left;
            if (Math.abs(offset)<track.clientWidth*.5 || Math.abs(offset)>track.clientWidth*1.5) return stop;
            track.scrollBy({left:offset,behavior:"instant"});
        }
        return {moved:true};
    }
    return result;
    };
    if (command) return inspect();
    // Read only ended resources. The earlier native request observations remain
    // available when a site clears the performance buffer or uses a cached asset.
    // Android has already confirmed onPageFinished for the intended top-level
    // document. Some WebViews leave the optional loadEventEnd timing at zero.
    const videos=document.getElementsByTagName("video");
    const load={ready:document.readyState==="complete",interactive:document.readyState==="interactive",
        timed:false,cursor:0,entries:[],more:false,players:Math.min(100,videos.length),metadata:false};
    for (let i=0;i<load.players;i++) if(videos[i].readyState>=1) { load.metadata=true; break; }
    try {
        const navigation=performance.getEntriesByType("navigation")[0];
        load.timed=!!(navigation && navigation.loadEventEnd>0);
        const resources=performance.getEntriesByType("resource");
        let index=offset>=0 && offset<=resources.length?offset:0, size=0;
        if (resources.length>100000) return {stop:true,reason:"limit",load};
        while(index<resources.length && load.entries.length<48 && size<32768) {
            const item=resources[index++], tag=item.initiatorType;
            if (!item.responseEnd || item.responseStatus>=400 ||
                !["audio","video","img","image","source","fetch","xmlhttprequest","link","other"].includes(tag))
                continue;
            const name=item.name;
            if (typeof name!=="string" || name.length>8192 || !name.startsWith("https://")) continue;
            const mediaType=/^(video|audio|image)\//i.exec(item.contentType||"");
            if (!mediaType && !["img","image","video","audio"].includes(tag) &&
                !/\.(?:mp4|m4a|webm|mpd|m3u8|m4s|ts|aac|mov|mp3|avif|webp|jpe?g|png)(?:\?|$)|[?&](?:asset_id|efg|track_type|mime|mime_type|content-type)=/i.test(name))
                continue;
            size+=name.length;
            const type=mediaType?mediaType[1].toLowerCase():tag;
            load.entries.push([name,type==="image"?"img":type]);
        }
        load.cursor=index;
        load.more=index<resources.length;
    } catch (_) { /* WebView's request callback still runs without Resource Timing. */ }
    const result=inspect();
    result.load=load;
    return result;
})
