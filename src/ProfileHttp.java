package pk.baithak;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;

/** Authenticated exact-ID profile lookup. Only the signed-in owner can write their HD photo. */
final class ProfileHttp {
 static final int MAX_IMAGE=160000;
 static final LinkedHashMap<String,long[]> rates=new LinkedHashMap<>(16,.75f,true);
 static synchronized boolean allow(String key,int count){
  long now=System.currentTimeMillis();long[] v=rates.get(key);
  if(v==null||now-v[0]>10000){v=new long[]{now,0};rates.put(key,v);}
  while(rates.size()>2000)rates.remove(rates.keySet().iterator().next());
  return ++v[1]<=count;
 }
 static String hash(String thumb){return ApprovalStore.hex(ApprovalStore.digest(thumb));}
 static String validate(String image)throws IOException{
  if(image.length()<4||image.length()>MAX_IMAGE||image.length()%4!=0||!image.matches("[A-Za-z0-9+/]+={0,2}"))throw new IOException("Invalid photo");
  byte[] jpeg;try{jpeg=Base64.getDecoder().decode(image);}catch(IllegalArgumentException e){throw new IOException("Invalid photo");}
  if(jpeg.length<8||jpeg.length>120000||(jpeg[0]&255)!=255||(jpeg[1]&255)!=216)throw new IOException("Use a JPEG photo");
  try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))){
   if(in==null)throw new IOException("Invalid photo");
   Iterator<ImageReader> it=ImageIO.getImageReaders(in);if(!it.hasNext())throw new IOException("Invalid photo");
   ImageReader reader=it.next();
   try{reader.setInput(in,true,true);int w=reader.getWidth(0),h=reader.getHeight(0);
    if(!reader.getFormatName().equalsIgnoreCase("JPEG")||w<1||h<1||w!=h||w>512||h>512||reader.read(0)==null)throw new IOException("Invalid photo dimensions");
   }finally{reader.dispose();}
  }catch(RuntimeException ex){throw new IOException("Invalid photo",ex);}
  return image;
 }
 static final class Photos {
  final String base,key;
  Photos(ApprovalStore store)throws IOException{
   if(!(store.backend instanceof ApprovalStore.Remote))throw new IOException("HD storage not configured");
   ApprovalStore.Remote r=(ApprovalStore.Remote)store.backend;
   base=r.endpoint.substring(0,r.endpoint.indexOf("/rest/v1/"))+"/rest/v1/baithak_profile_photos";key=r.key;
  }
  String request(String method,String query,String body)throws IOException{
   HttpURLConnection c=(HttpURLConnection)new URL(base+query).openConnection();c.setConnectTimeout(7000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
   c.setRequestMethod(method);c.setRequestProperty("apikey",key);if(!key.startsWith("sb_secret_"))c.setRequestProperty("Authorization","Bearer "+key);
   c.setRequestProperty("Accept","application/json");c.setRequestProperty("Prefer",method.equals("POST")?"resolution=merge-duplicates,return=minimal":"return=minimal");
   try{
    if(body!=null){byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
    int code=c.getResponseCode();if(code<200||code>=300)throw new IOException("Profile photo database unavailable");
    try(InputStream in=c.getInputStream()){return new String(ApprovalStore.readLimited(in,MAX_IMAGE+1000),StandardCharsets.UTF_8);}
   }finally{c.disconnect();}
  }
  String get(ApprovalStore.Member m)throws IOException{
   if(m.photo.isEmpty())return "";
   String raw=request("GET","?member_id=eq."+m.id+"&select=thumb_hash,image",null).trim();
   if(raw.equals("[]"))return "";
   if(!raw.startsWith("[")||!raw.endsWith("]"))throw new IOException("Invalid photo response");
   Map<String,String> item=SupabaseVerifier.top(raw.substring(1,raw.length()-1));
   String thumb=SupabaseVerifier.str(item.get("thumb_hash")),image=SupabaseVerifier.str(item.get("image"));
   return hash(m.photo).equals(thumb)&&image!=null&&image.length()<=MAX_IMAGE?image:"";
  }
  void save(ApprovalStore.Member m,String image)throws IOException{
   if(image.isEmpty()){request("DELETE","?member_id=eq."+m.id,null);return;}
   request("POST","?on_conflict=member_id","{\"member_id\":\""+m.id+"\",\"thumb_hash\":\""+hash(m.photo)+"\",\"image\":\""+image+"\"}");
  }
 }
 static String body(Map<String,String> h,InputStream in,int max)throws IOException{
  int n;try{n=Integer.parseInt(h.getOrDefault("content-length","-1"));}catch(NumberFormatException e){throw new IOException("Invalid body");}
  if(n<0||n>max||h.containsKey("transfer-encoding"))throw new IOException("Invalid body");
  return new String(WsTransport.readN(in,n),StandardCharsets.UTF_8);
 }
 static String profile(ApprovalStore store,ApprovalStore.Member m,String actor,String image){
  return "{\"id\":\""+m.id.substring(0,12)+"\",\"name\":\""+ApprovalHttp.escape(m.name)+"\",\"relation\":\""+(m.id.equals(actor)?"SELF":store.relation(actor,m.id))+"\",\"thumbnail\":\""+m.photo+"\",\"image\":\""+image+"\"}";
 }
 static boolean handle(String method,String path,Map<String,String> h,InputStream in,OutputStream out,OnlineRoomServer server)throws IOException{
  boolean lookup=path.matches("/player-profile/[0-9a-f]{12}"),friend=path.matches("/player-friend/[0-9a-f]{12}"),photo=path.equals("/profile-photo");
  if(!lookup&&!friend&&!photo)return false;
  if(server.accountVerifier==null||server.approvals==null){ApprovalHttp.send(out,503,"text/plain","Account service unavailable");return true;}
  String token=h.get("authorization"),actor;
  try{if(token==null||!token.startsWith("Bearer "))throw new IOException();String uuid=server.accountVerifier.verify(token.substring(7));actor=ApprovalStore.hex(ApprovalStore.digest("Baithak account v24:"+uuid));if(!server.approvals.approved(actor))throw new IOException();}
  catch(Exception e){ApprovalHttp.send(out,401,"text/plain","Sign in with your Baithak account");return true;}
  if(!allow(actor+(lookup?"read":photo?"photo":"friend"),lookup?10:3)){ApprovalHttp.send(out,400,"text/plain","Please wait a few seconds");return true;}
  try{
   if(lookup&&method.equals("GET")){
    ApprovalStore.Member m=server.approvals.lookupPublic(path.substring(path.lastIndexOf('/')+1));if(m==null){ApprovalHttp.send(out,404,"text/plain","Player not found");return true;}
    String image="";try{image=new Photos(server.approvals).get(m);}catch(IOException e){/* Show the existing thumbnail if HD storage is temporarily unavailable. */}
    ApprovalHttp.send(out,200,"application/json",profile(server.approvals,m,actor,image));return true;
   }
   if(photo&&method.equals("POST")){
    String data=body(h,in,MAX_IMAGE+3000);int i=data.indexOf('\n');if(i<0)throw new IOException("Invalid photo");
    String thumb=data.substring(0,i),image=data.substring(i+1);ApprovalStore.Member m=server.approvals.get(actor);
    if(m==null||!OnlineWire.validPhoto(thumb)||!thumb.equals(m.photo))throw new IOException("Save thumbnail first");
    if(thumb.isEmpty()!=image.isEmpty())throw new IOException("Invalid photo");
    if(!image.isEmpty())validate(image);
    new Photos(server.approvals).save(m,image);ApprovalHttp.send(out,200,"application/json","{\"saved\":true}");return true;
   }
   if(friend&&method.equals("POST")){
    ApprovalStore.Member m=server.approvals.lookupPublic(path.substring(path.lastIndexOf('/')+1));if(m==null||m.id.equals(actor))throw new IOException("Player unavailable");
    String action=body(h,in,16);if(!Arrays.asList("SEND","ACCEPT","REJECT","REMOVE").contains(action))throw new IOException("Invalid friend request");
    server.approvals.changeFriend(actor,m.id,action);synchronized(server.social){server.social.presence();}
    ApprovalHttp.send(out,200,"application/json","{\"relation\":\""+server.approvals.relation(actor,m.id)+"\"}");return true;
   }
   ApprovalHttp.send(out,405,"text/plain","Method not allowed");return true;
  }catch(IOException|RuntimeException ex){ApprovalHttp.send(out,400,"text/plain","Could not complete profile action. Try again.");return true;}
 }
}
