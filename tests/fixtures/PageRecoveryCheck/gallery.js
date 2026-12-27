/* No URL literal or media element exists in the initial page. Generated data is local to the test package. */
(function () {
    const mode = "__CASE__", code=location.pathname.split("/")[2], album=/^(PHOTOS|NUMBERED|CONFLICT|SLOW_ALBUM|VIDEOS|MIXED|RESUME|STALLED|LOOP|OPENEND|UNKNOWN|PARTIAL|DUPLICATES)$/.test(mode);
    const url=name=>["https:", "", "media."+"cdninstagram.com",name].join("/")+"?sig=test_not_for_logs";
    const tag=(kind,attrs,parent)=>{
        const element=document.createElement(kind);
        for (const key in attrs) element.setAttribute(key,attrs[key]);
        parent.appendChild(element);return element;
    };
    let p=mode==="MIXED"||mode==="NUMBERED"?2:1;
    function draw() {
        const owner=mode==="WRONG"?"Other123":code;
        if(mode==="TIMEOUT" || mode==="RENDERER") return;
        const root=tag("article",{"data-post-id":owner,style:"width:340px;min-height:320px"},document.body);
        if (mode==="LOGIN_JS") {tag("input",{type:"password"},root);return;}
        const panel=tag("section",{"data-child-id":"frame"+p},root);
        if (album) {
            if(!["LOOP","UNKNOWN","OPENEND"].includes(mode)) root.dataset.count="3";
            panel.dataset.slideIndex=String(p-1);
            panel.dataset.active="true";
            panel.setAttribute("aria-posinset",p);
            if (mode==="NUMBERED" || mode==="CONFLICT") {
                panel.setAttribute("aria-roledescription","slide");
                panel.setAttribute("aria-label","Slide "+p+" of "+(mode==="CONFLICT"?4:3));
                panel.removeAttribute("data-slide-index");panel.removeAttribute("aria-posinset");
                if (mode==="NUMBERED") root.removeAttribute("data-count");
            }
            const button=(delta,stop)=>{
                const control=tag(mode==="NUMBERED"?"div":"button",{"role":"button","aria-label":delta>0?"Next":"Previous"},root);
                control.textContent=delta>0?"Next":"Previous";
                if (stop) {control.disabled=true;control.setAttribute("aria-disabled","true");return;}
                control.onclick=()=>{
                    if(mode==="STALLED"||mode==="OPENEND"&&p===3) return;
                    if(mode==="MIXED"&&p===2&&delta>0&&!window.seenFirst) {root.remove();return;}
                    setTimeout(()=>{
                        root.remove();
                        p=mode==="LOOP"&&p===3?1:p+delta;
                        draw();
                    },85);
                };
            };
            if (p===1) window.seenFirst=true;
            button(-1,p===1);
            button(1,p===3&&mode!=="LOOP"&&mode!=="OPENEND");
        }
        const unrelated=tag("aside",{"data-recommendation":"true"},root);
        tag("video",{src:url("neighbor.mp4"),width:3840,height:2160,preload:"none"},unrelated);
        tag("img",{src:url("avatar.png"),width:6720,height:4480},unrelated);
        const video=mode==="VIDEO"||mode==="VIDEOS"||mode==="BLOB"||mode==="SILENT"||
            mode==="OBSERVED"||mode==="MANIFEST"||mode==="LATE_PAIR"||
            mode==="MIXED"&&p===2;
        if(video) {
            const key="v"+p;
            const v=tag("video",{preload:"none","data-asset-id":key,"data-timeline":"a",
                width:1280,height:720,poster:url("poster.png")},panel);
            if (mode==="BLOB") {v.src="blob:"+location.origin+"/test";return;}
            if (mode==="MANIFEST" || mode==="OBSERVED" || mode==="LATE_PAIR") {
                v.src=URL.createObjectURL(new Blob([], {type:"video/mp4"}));
                if (mode==="MANIFEST") {
                    v.dataset.dashManifest='<MPD><Period><AdaptationSet contentType="video">'+
                        '<Representation width="1920" height="1080" bandwidth="5400000"><BaseURL>'+
                        url("high.mp4")+'</BaseURL></Representation></AdaptationSet><AdaptationSet contentType="audio">'+
                        '<Representation bandwidth="128000"><BaseURL>'+url("matching.m4a")+
                        '</BaseURL></Representation></AdaptationSet></Period></MPD>';
                } else {
                    function request(file,type,id,clock,w,h,extra="") {
                        const u=url(file)+"&asset_id="+id+"&timeline_id="+clock+"&track_type="+type+
                            "&width="+w+"&height="+h+extra;
                        fetch(u,{mode:"no-cors"}).catch(()=>{});
                    }
                    request("neighbor.mp4","video","other","a",3840,2160);
                    request("neighbor.mp4","video",key,"a",3840,2160,"&range=1-12");
                    request("wrong.m4a","audio",key,"else",0,0);
                    request("wrong.m4a","audio","other","a",0,0);
                    if (mode==="LATE_PAIR") {
                        // Fill the former observation budget with site resources. A verified
                        // but smaller option arrives before the player gets both full tracks.
                        for(let i=0;i<175;i++) fetch(url("site"+i+".js"),{mode:"no-cors"}).catch(()=>{});
                        request("low.mp4","muxed",key,"a",1280,720);
                        panel.dataset.renditionsComplete="true";
                        setTimeout(()=>request("high.mp4","video",key,"a",1920,1080),1650);
                        setTimeout(()=>request("matching.m4a","audio",key,"a",0,0),2460);
                    } else {
                        request("matching.m4a","audio",key,"a",0,0);
                        request("high.mp4","video",key,"a",1920,1080);
                    }
                }
                return;
            }
            if (mode==="SILENT") {
                v.setAttribute("data-has-audio","false");
                tag("source",{type:"video/mp4",src:url("silent.mp4"),width:1920,height:1080},v);
            } else if(mode==="VIDEOS"&&p===2) {
                tag("source",{type:"video/mp4",src:url("other.mp4"),width:960,height:540},v);
            } else {
                tag("source",{type:"video/mp4",src:url("low.mp4"),width:1280,height:720},v);
                setTimeout(()=>{
                    tag("source",{type:"video/mp4",src:url("high.mp4"),width:1920,height:1080,"data-video-only":"true"},v);
                    tag("audio",{"data-asset-id":key,"data-timeline":"wrong",src:url("wrong.m4a"),preload:"none"},panel);
                    tag("audio",{"data-asset-id":"other","data-timeline":"a",src:url("wrong.m4a"),preload:"none"},panel);
                    tag("audio",{"data-asset-id":key,"data-timeline":"a",src:url("matching.m4a"),preload:"none"},panel);
                },350);
            }
        } else {
            const img=tag("img",{src:url("tiny.png"),width:320,height:240},panel);
            if (mode==="TRANSIENT" || mode==="LATE_CONFLICT") {
                panel.dataset.renditionsComplete="true";
                setTimeout(()=>{
                    img.src=url("pic1.png"); img.width=4000; img.height=3000;
                },780);
                setTimeout(()=>{
                    if (mode==="LATE_CONFLICT") root.dataset.postId="Unexpected";
                    img.src=url("tiny.png"); img.width=320; img.height=240;
                },1680);
                return;
            }
            if (mode==="DELAYED") img.setAttribute("aria-busy","true");
            if (mode==="STRUCTURED") {
                const record=(address,id)=> {
                    const data=tag("script",{type:"application/ld+json"},panel);
                    data.textContent=JSON.stringify({"@type":"ImageObject",identifier:id,
                        width:id?4000:6800,height:id?3000:5100,contentUrl:address});
                };
                record(url("unrelated.png"),"");
                record(url("unrelated.png"),"frame9");
                setTimeout(()=>record(url("pic1.png"),"frame1"),350);
                return;
            }
            setTimeout(()=>{
                const pos=mode==="DUPLICATES"?1:p;
                const sizes=[[4000,3000],[1600,1200],[2048,1536]][pos-1];
                img.setAttribute("width",sizes[0]);img.setAttribute("height",sizes[1]);
                img.src=url("pic"+pos+".png");
                img.srcset=url("tiny.png")+" 320w, "+img.src+" "+sizes[0]+"w";
                img.removeAttribute("aria-busy");
            },mode==="DELAYED"?2100:420);
        }
        if (mode!=="PHOTO"&&mode!=="VIDEO") setTimeout(()=>panel.dataset.renditionsComplete="true",550);
        if (mode==="CHANGE") setTimeout(()=>history.pushState({},"","/p/Other123/"),300);
    }
    setTimeout(draw,mode==="SLOW_ALBUM"?9000:mode==="SLOW" || mode==="CANCEL"?4500:100);
})();
