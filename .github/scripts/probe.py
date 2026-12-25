"""Trial only: which plan schemas does Gemini accept?"""
import json, os, time, urllib.request, urllib.error
F="backoutPlan checklist code comment description endsAt outcome permissionId plannedAt reason resultNote riskLevel role startsAt steps targetSystemId targetUserId title toUserId userPermissionId validUntil version".split()
R=[f"R{i}" for i in range(1,12)]
A="admin1 auditor1 dir1 emp1 emp2 mgr1 mgr2 owner1 owner2 sec1 sec2".split()
T={"type":"string"}
def obj(p,req): return {"type":"object","properties":p,"required":req,"additionalProperties":False}
def schema(limits,enums,body):
    e=lambda v:{"type":"string","enum":v} if enums else T
    b=obj({f:({"type":"array","items":T} if f=="checklist" else T) for f in F},[]) if body else T
    st=obj({"actor":e(A),"method":e(["DELETE","GET","PATCH","POST","PUT"]),"path":T,"body":b,"goal":e(R)},["actor","method","path"])
    steps={"type":"array","items":st}; sc={"type":"array"}
    if limits: steps.update(minItems=1,maxItems=15); sc.update(minItems=5,maxItems=5)
    sc["items"]=obj({"name":T,"rule":e(R),"description":T,"steps":steps},["name","rule","description","steps"])
    return obj({"scenarios":sc},["scenarios"])
def ask(name,s):
    d={"contents":[{"role":"user","parts":[{"text":"Write a plan with one scenario with one step: emp1, GET, /api/changes."}]}],
       "generationConfig":{"responseMimeType":"application/json","responseJsonSchema":s}}
    for i in range(4):
        q=urllib.request.Request("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent",json.dumps(d).encode(),{"Content-Type":"application/json","x-goog-api-key":os.environ["GEMINI_API_KEY"]})
        t=time.time()
        try:
            with urllib.request.urlopen(q,timeout=120) as r:
                a=json.load(r); print(name,200,f"{time.time()-t:.0f}s",a["candidates"][0].get("finishReason"),a.get("usageMetadata"),flush=True); return
        except urllib.error.HTTPError as x:
            m=json.load(x)["error"]; print(name,x.code,f"{time.time()-t:.0f}s",m["message"][:200],flush=True)
            if x.code<429: return
        except Exception as x: print(name,type(x).__name__,f"{time.time()-t:.0f}s",flush=True)
        time.sleep(15)
ask("limits+enums+fields",schema(1,1,1)); ask("enums+fields",schema(0,1,1)); ask("fields",schema(0,0,1)); ask("enums",schema(0,1,0))
