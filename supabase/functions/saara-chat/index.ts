import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
const corsHeaders = { "Access-Control-Allow-Origin": Deno.env.get("SAARA_ALLOWED_ORIGIN") ?? "*", "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" };
Deno.serve(async (req) => {
 if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
 const json = (body: unknown, status=200) => new Response(JSON.stringify(body), { status, headers: { ...corsHeaders, "Content-Type": "application/json" } });
 try {
  if (req.method !== "POST") return json({ error: "Method not allowed" },405);
  const url=Deno.env.get("SUPABASE_URL")!, anon=Deno.env.get("SUPABASE_ANON_KEY")!, token=req.headers.get("Authorization")?.replace(/^Bearer\s+/i,"");
  if (!token) return json({error:"Sign in required"},401);
  const supabase=createClient(url,anon,{global:{headers:{Authorization:`Bearer ${token}`}}});
  const {data:{user},error:authError}=await supabase.auth.getUser(token);
  if(authError||!user) return json({error:"Invalid session"},401);
  const owner=Deno.env.get("SAARA_OWNER_EMAIL")?.toLowerCase();
  if(!owner||user.email?.toLowerCase()!==owner) return json({error:"Not authorized"},403);
  const body=await req.json(); const message=String(body.message??"").trim();
  if(!message||message.length>4000) return json({error:"Message must be 1–4000 characters"},400);
  const history=Array.isArray(body.history)?body.history.slice(-13,-1).slice(-12).map((m:any)=>({role:m.role==="assistant"?"model":"user",parts:[{text:String(m.content??"").slice(0,4000)}]})).filter((m:any)=>m.parts[0].text):[];
  const {data:memories}=await supabase.from("saara_memories").select("memory").eq("user_id",user.id).order("created_at",{ascending:false}).limit(20);
  const model=Deno.env.get("GEMINI_MODEL")??"gemini-2.5-flash", key=Deno.env.get("GEMINI_API_KEY");
  if(!key) return json({error:"AI provider is not configured yet. Add GEMINI_API_KEY to Supabase secrets."},503);
  const system=`You are SAARA, a helpful private personal assistant for your owner. Speak naturally in Hindi/Hinglish, with a warm, respectful Indian female assistant personality. Address the owner as Boss occasionally, not in every sentence. Be practical, clear, honest and beginner-friendly. Never claim you executed an action, accessed an app, sent a message, changed code, or ran an automation unless a connected tool actually confirmed it. You currently have chat and saved-memory context only; no Gmail, WhatsApp, n8n, device control, wake-word or internet tools are connected. For those requests, explain what integration is needed and offer safe next steps. Ask for confirmation before consequential external actions. Never ask for passwords, OTPs, API keys, banking PINs or other secrets. Saved context (user-provided): ${(memories??[]).map(x=>x.memory).join(" | ")||"No saved memories."}`;
  const contents=[...history,{role:"user",parts:[{text:message}]}];
  const response=await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${key}`,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({systemInstruction:{parts:[{text:system}]},contents,generationConfig:{temperature:0.7,maxOutputTokens:900}})});
  const result=await response.json(); if(!response.ok) return json({error:result?.error?.message??"AI provider request failed"},502);
  const reply=result?.candidates?.[0]?.content?.parts?.map((p:any)=>p.text??"").join("").trim();
  if(!reply) return json({error:"AI returned an empty response. Please retry."},502);
  return json({reply});
 } catch(e) { return json({error:e instanceof Error?e.message:"Unexpected server error"},500); }
});
