package pk.baithak;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;

/** Persistence-first allowlist. Raw device and admin credentials are never saved here. */
final class ApprovalStore {
 static final String PENDING="PENDING", APPROVED="APPROVED", REJECTED="REJECTED", BLOCKED="BLOCKED", REMOVED="REMOVED";
 static final int MAX=500;
 static class Member {
  final String id,name,status,photo;final long created;
  Member(String id,String name,String status,long created){this(id,name,status,created,"");}
  Member(String id,String name,String status,long created,String photo){this.id=id;this.name=name;this.status=status;this.created=created;this.photo=photo;}
 }
 interface Backend {byte[] load()throws IOException;void save(byte[] data)throws IOException;}
 final Backend backend;final byte[] adminDigest;
 static final class VoiceRoom {
  final String code,owner,name;final boolean locked;
  VoiceRoom(String code,String owner,String name){this(code,owner,name,false);}
  VoiceRoom(String code,String owner,String name,boolean locked){this.code=code;this.owner=owner;this.name=name;this.locked=locked;}
 }
 private Map<String,Member> members;
 private Map<String,VoiceRoom> voiceRooms;
 private Map<String,String> relationships = new LinkedHashMap<>();
 // A directed request stores the requester; accepted relationships are unordered.
 static String relationshipKey(String a,String b){return a.compareTo(b)<0?a+":"+b:b+":"+a;}
 synchronized Member lookupPublic(String id)throws IOException {
  recover();if(id==null||!id.matches("[0-9a-f]{12}"))return null;
  Member found=null;for(Member m:members.values())if(APPROVED.equals(m.status)&&m.id.startsWith(id)){if(found!=null)return null;found=m;}return found;
 }
 synchronized Member registerAccount(String uuid,String name)throws IOException{
  recover();if(!uuid.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))throw new IOException("Invalid account");
  String id=hex(digest("Baithak account v24:"+uuid));Member m=members.get(id);
  if(m!=null)return m;if(members.size()>=MAX)throw new IOException("Account limit reached");
  for(Member other:members.values())if(other.id.substring(0,12).equals(id.substring(0,12)))throw new IOException("ID collision; contact support");
  Member entry=new Member(id,OnlineWire.name(name),APPROVED,System.currentTimeMillis());
  Map<String,Member> next=new LinkedHashMap<>(members);next.put(id,entry);commit(next);return entry;
 }
 synchronized String relation(String a,String b){String v=relationships.get(relationshipKey(a,b));return v==null?"NONE":v.equals("FRIENDS")?"FRIENDS":v.equals(a)?"OUTGOING":"INCOMING";}
 synchronized boolean friends(String a,String b){return approved(a)&&approved(b)&&"FRIENDS".equals(relation(a,b));}
 synchronized void changeFriend(String actor,String target,String action)throws IOException{
  recover();if(actor.equals(target)||!approved(actor)||!approved(target))throw new IOException("Player unavailable");
  String key=relationshipKey(actor,target),state=relation(actor,target);
  Map<String,String> next=new LinkedHashMap<>(relationships);
  if(action.equals("SEND")){
   if(!state.equals("NONE"))throw new IOException("Request already exists");
   long count=next.keySet().stream().filter(k->k.contains(actor)).count();if(count>=100||next.size()>=2000)throw new IOException("Friend limit reached");
   next.put(key,actor);
  }else if(action.equals("ACCEPT")){
   if(!state.equals("INCOMING"))throw new IOException("No incoming request");
   next.put(key,"FRIENDS");
  }else if(action.equals("REJECT")){
   if(!state.equals("INCOMING"))throw new IOException("No incoming request");next.remove(key);
  }else if(action.equals("REMOVE")){
   if(!state.equals("FRIENDS")&&!state.equals("OUTGOING"))throw new IOException("No friendship/request");next.remove(key);
  }else throw new IOException("Invalid friend action");
  commitAll(members,voiceRooms,next);
 }

 private boolean healthy=true;
 private long rateStart;private int requests;
 ApprovalStore(Backend b,String adminPassword)throws IOException{
  if(adminPassword==null||adminPassword.length()<32)throw new IOException("Set BAITHAK_ADMIN_KEY to at least 32 random characters");
  backend=b;adminDigest=digest(adminPassword);loadSnapshot(b.load());
 }
 static byte[] digest(String s){try{return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));}catch(GeneralSecurityException e){throw new IllegalStateException(e);}}
 static String hex(byte[] a){StringBuilder b=new StringBuilder(a.length*2);char[] digits="0123456789abcdef".toCharArray();for(byte x:a){b.append(digits[(x&255)>>4]);b.append(digits[x&15]);}return b.toString();}
 static byte[] unhex(String s)throws IOException{if(s.length()%2!=0||s.length()>400000)throw new IOException("Invalid stored data");byte[] b=new byte[s.length()/2];for(int i=0;i<b.length;i++){int a=Character.digit(s.charAt(i*2),16),c=Character.digit(s.charAt(i*2+1),16);if(a<0||c<0)throw new IOException("Invalid stored data");b[i]=(byte)(a*16+c);}return b;}
 static boolean validId(String id){return id!=null&&id.matches("[0-9a-f]{64}");}
 static String id(String device)throws IOException{if(!validId(device))throw new IOException("Invalid player identity");return hex(digest(device));}
 boolean admin(String key){return key!=null&&key.length()<=512&&MessageDigest.isEqual(adminDigest,digest(key));}
 synchronized Member register(String device,String name)throws IOException{
  recover();String id=id(device);Member m=members.get(id);
  if(m!=null&&(!m.status.equals(REMOVED)))return m;
  long now=System.currentTimeMillis();if(now-rateStart>60000){rateStart=now;requests=0;}
  if(++requests>20)throw new IOException("Too many registrations. Try again later.");
  if(members.size()>=MAX&&m==null)throw new IOException("Registration limit reached. Contact admin.");
  Member entry=new Member(id,OnlineWire.name(name),PENDING,now);
  Map<String,Member> next=new LinkedHashMap<>(members);next.put(id,entry);commit(next);return entry;
 }
 synchronized Member get(String id){return members.get(id);}
 synchronized boolean approved(String id){Member m=members.get(id);return healthy&&m!=null&&APPROVED.equals(m.status);}
 synchronized List<Member> list()throws IOException{recover();return new ArrayList<>(members.values());}
 synchronized void change(String id,String status)throws IOException{
  recover();if(!validId(id)||!validStatus(status)||PENDING.equals(status))throw new IOException("Invalid member action");
  Member m=members.get(id);if(m==null)throw new IOException("Member not found");
  Map<String,Member> next=new LinkedHashMap<>(members);next.put(id,new Member(id,m.name,status,m.created,m.photo));commit(next);
 }
 void recover()throws IOException{if(!healthy){loadSnapshot(backend.load());healthy=true;}}
 void loadSnapshot(byte[] data)throws IOException{
  Map<String,Member> m=decode(data);
  LinkedHashMap<String,VoiceRoom> r=new LinkedHashMap<>();Set<String> owners=new HashSet<>();
  for(String line:new String(data,StandardCharsets.UTF_8).split("\n"))if(line.startsWith("ROOM\t")){
   String[] f=line.split("\t",-1);
   if((f.length!=4&&f.length!=5)||f.length==5&&!f[4].matches("[01]")||!f[1].matches("[A-Z2-9]{9}")||!validId(f[2])||!m.containsKey(f[2])||!owners.add(f[2])||r.containsKey(f[1]))throw new IOException("Invalid voice room metadata");
   String name=OnlineWire.text(new String(unhex(f[3]),StandardCharsets.UTF_8),32);
   if(name.isEmpty())throw new IOException("Invalid voice room name");
   r.put(f[1],new VoiceRoom(f[1],f[2],name,f.length==5&&f[4].equals("1")));
  }
  if(r.size()>100)throw new IOException("Too many stored voice rooms");
  Map<String,String> rel=new LinkedHashMap<>();
  for(String line:new String(data,StandardCharsets.UTF_8).split("\n"))if(line.startsWith("FRIEND\t")){
   String[] f=line.split("\t",-1);if(f.length!=4||!validId(f[1])||!validId(f[2])||f[1].compareTo(f[2])>=0||!m.containsKey(f[1])||!m.containsKey(f[2])||!(f[3].equals("FRIENDS")||f[3].equals(f[1])||f[3].equals(f[2]))||rel.put(relationshipKey(f[1],f[2]),f[3])!=null)throw new IOException("Invalid friend metadata");
  }
  if(rel.size()>2000)throw new IOException("Friend metadata too large");
  members=m;voiceRooms=r;relationships=rel;
 }
 synchronized VoiceRoom ownRoom(String owner)throws IOException{recover();for(VoiceRoom r:voiceRooms.values())if(r.owner.equals(owner))return r;return null;}
 synchronized VoiceRoom voiceRoom(String code)throws IOException{recover();VoiceRoom r=voiceRooms.get(code);return r!=null&&approved(r.owner)?r:null;}
 synchronized VoiceRoom createVoiceRoom(String owner,String name)throws IOException{
  recover();if(!approved(owner))throw new IOException("Access not approved");
  VoiceRoom old=ownRoom(owner);if(old!=null)return old;
  if(voiceRooms.size()>=100)throw new IOException("Voice room limit reached");
  name=OnlineWire.text(name,32);if(name.isEmpty())throw new IOException("Choose a room name");
  String code;SecureRandom random=new SecureRandom();do{code=OnlineWire.code(random);}while(voiceRooms.containsKey(code));
  VoiceRoom r=new VoiceRoom(code,owner,name);Map<String,VoiceRoom> next=new LinkedHashMap<>(voiceRooms);next.put(code,r);commitAll(members,next);return r;
 }
 synchronized VoiceRoom lockVoiceRoom(String owner,String code,boolean locked)throws IOException{
  recover();VoiceRoom room=voiceRooms.get(code);if(room==null||!room.owner.equals(owner)||!approved(owner))throw new IOException("Only the room owner can lock or unlock");
  VoiceRoom updated=new VoiceRoom(room.code,room.owner,room.name,locked);Map<String,VoiceRoom> next=new LinkedHashMap<>(voiceRooms);next.put(code,updated);commitAll(members,next);return updated;
 }
 synchronized Member updateProfile(String id,String name,String photo)throws IOException{
  recover();Member m=members.get(id);if(!approved(id)||m==null)throw new IOException("Approved account required");
  name=OnlineWire.text(name,18);if(name.isEmpty()||!OnlineWire.validPhoto(photo))throw new IOException("Invalid name or profile picture");
  Member updated=new Member(id,name,m.status,m.created,photo);Map<String,Member> next=new LinkedHashMap<>(members);next.put(id,updated);commit(next);return updated;
 }
 synchronized void deleteVoiceRoom(String owner,String code)throws IOException{
  recover();VoiceRoom r=voiceRooms.get(code);if(r==null||!r.owner.equals(owner)||!approved(owner))throw new IOException("Only the room owner can delete it");
  Map<String,VoiceRoom> next=new LinkedHashMap<>(voiceRooms);next.remove(code);commitAll(members,next);
 }
 
 void commit(Map<String,Member> next)throws IOException{commitAll(next,voiceRooms);}
 void commitAll(Map<String,Member> next,Map<String,VoiceRoom> rooms)throws IOException{
  commitAll(next,rooms,relationships);
 }
 void commitAll(Map<String,Member> next,Map<String,VoiceRoom> rooms,Map<String,String> rel)throws IOException{
  StringBuilder data=new StringBuilder(new String(encode(next),StandardCharsets.UTF_8));
  for(VoiceRoom r:rooms.values())data.append("ROOM\t").append(r.code).append('\t').append(r.owner).append('\t').append(hex(r.name.getBytes(StandardCharsets.UTF_8))).append('\t').append(r.locked?"1":"0").append('\n');
  for(Map.Entry<String,String> e:rel.entrySet()){String[] ids=e.getKey().split(":");data.append("FRIEND\t").append(ids[0]).append('\t').append(ids[1]).append('\t').append(e.getValue()).append('\n');}
  byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
  if(bytes.length>190000)throw new IOException("Metadata storage capacity reached");
  try{backend.save(bytes);members=next;voiceRooms=rooms;relationships=rel;}catch(IOException ex){healthy=false;throw ex;}
 }
 static boolean validStatus(String s){return Arrays.asList(PENDING,APPROVED,REJECTED,BLOCKED,REMOVED).contains(s);}
 static byte[] encode(Map<String,Member> all){
  StringBuilder b=new StringBuilder("BAITHAK1\n");
  for(Member m:all.values())b.append(m.id).append('\t').append(m.status).append('\t').append(m.created).append('\t').append(hex(m.name.getBytes(StandardCharsets.UTF_8))).append('\t').append(m.photo).append('\n');
  return b.toString().getBytes(StandardCharsets.UTF_8);
 }
 static Map<String,Member> decode(byte[] b)throws IOException{
  LinkedHashMap<String,Member> m=new LinkedHashMap<>();if(b.length==0)return m;
  String[] lines=new String(b,StandardCharsets.UTF_8).split("\n");
  if(!lines[0].equals("BAITHAK1"))throw new IOException("Invalid approval snapshot");
  for(int i=1;i<lines.length;i++){if(lines[i].startsWith("ROOM\t")||lines[i].startsWith("FRIEND\t"))continue;String[] f=lines[i].split("\t",-1);if((f.length!=4&&f.length!=5)||f.length==5&&!OnlineWire.validPhoto(f[4])||!validId(f[0])||!validStatus(f[1]))throw new IOException("Invalid approval snapshot row");try{m.put(f[0],new Member(f[0],OnlineWire.name(new String(unhex(f[3]),StandardCharsets.UTF_8)),f[1],Long.parseLong(f[2]),f.length==5?f[4]:""));}catch(RuntimeException e){throw new IOException("Invalid approval snapshot row",e);}}
  if(m.size()>MAX)throw new IOException("Approval snapshot too large");return m;
 }
 static byte[] readLimited(InputStream in,int max)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Response too large");out.write(buf,0,n);}return out.toByteArray();
 }
 static class Local implements Backend {
  final Path path;
  Local(String path){this.path=Paths.get(path).toAbsolutePath();}
  public byte[] load()throws IOException{return Files.exists(path)?Files.readAllBytes(path):new byte[0];}
  public void save(byte[] data)throws IOException{
   Path parent=path.getParent();Files.createDirectories(parent);Path tmp=Files.createTempFile(parent,"approval-",".tmp");
   try{try(FileOutputStream out=new FileOutputStream(tmp.toFile())){out.write(data);out.getFD().sync();}Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(tmp);}
  }
 }
 /** Supabase private state row via PostgREST. Use service-role secret only in the server environment. */
 static class Remote implements Backend {
  final String endpoint,key,rpc;
  Remote(String base,String key)throws IOException{this(base,key,false);}
  Remote(String base,String key,boolean accounts)throws IOException{
   if(base==null||key==null||key.isEmpty())throw new IOException("Cloud approval store is not configured");
   try{URL u=new URL(base);if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||u.getQuery()!=null||u.getRef()!=null)throw new IOException("Approval store needs HTTPS");}catch(MalformedURLException e){throw new IOException("Invalid approval store URL");}
   this.endpoint=base.replaceAll("/+$","")+"/rest/v1/"+(accounts?"baithak_account_state":"baithak_approval_state")+"?id=eq.1&select=snapshot";this.key=key;this.rpc=accounts?"baithak_save_accounts":"baithak_save_approval";
  }
  String request(String method,String body)throws IOException{
   HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestProperty("apikey",key);if(!key.startsWith("sb_secret_"))c.setRequestProperty("Authorization","Bearer "+key);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Cache-Control","no-cache");
   try{
    c.setRequestMethod(method);
    if(body!=null){c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Prefer","return=representation");c.setDoOutput(true);byte[] b=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(b.length);try(OutputStream o=c.getOutputStream()){o.write(b);}}
    int code=c.getResponseCode();if(code!=200)throw new IOException("Approval database HTTP "+code);
    try(InputStream in=c.getInputStream()){return new String(readLimited(in,400000),StandardCharsets.UTF_8);}
   }finally{c.disconnect();}
  }
  String extract(String json)throws IOException{Matcher m=Pattern.compile("\\[\\s*\\{\\s*\"snapshot\"\\s*:\\s*\"([0-9a-f]*)\"\\s*\\}\\s*\\]").matcher(json.trim());if(!m.matches())throw new IOException("Approval database row missing or invalid");return m.group(1);}
  public byte[] load()throws IOException{return unhex(extract(request("GET",null)));}
  // Java HttpURLConnection does not support PATCH on desktop JDK. Use a tightly scoped RPC defined by setup.sql.
  public void save(byte[] b)throws IOException{
   String val=hex(b);
   URL url=new URL(endpoint.substring(0,endpoint.indexOf("/rest/v1/"))+"/rest/v1/rpc/"+rpc);
   HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestMethod("POST");c.setRequestProperty("apikey",key);if(!key.startsWith("sb_secret_"))c.setRequestProperty("Authorization","Bearer "+key);c.setRequestProperty("Content-Type","application/json");c.setDoOutput(true);
   byte[] body=("{\"new_snapshot\":\""+val+"\"}").getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(body.length);
   try{try(OutputStream out=c.getOutputStream()){out.write(body);}if(c.getResponseCode()!=200)throw new IOException("Approval database save failed");try(InputStream in=c.getInputStream()){String response=new String(readLimited(in,400000),StandardCharsets.UTF_8).trim();if(!response.equals("\""+val+"\""))throw new IOException("Approval database save not confirmed");}}finally{c.disconnect();}
  }
 }
 static ApprovalStore fromEnv()throws IOException{return fromEnv(false);}
 static ApprovalStore fromEnv(boolean accounts)throws IOException{
  String key=System.getenv("BAITHAK_ADMIN_KEY"),remote=System.getenv("BAITHAK_DB_URL"),dbKey=System.getenv("BAITHAK_DB_KEY"),file=System.getenv("BAITHAK_APPROVAL_FILE");
  Backend backend;if(remote!=null&&!remote.isEmpty())backend=new Remote(remote,dbKey,accounts);else{
   if("true".equalsIgnoreCase(System.getenv("RENDER")))throw new IOException("Render needs durable approval database; set BAITHAK_DB_URL and BAITHAK_DB_KEY");
   if(file==null||file.isEmpty())file=accounts?"baithak-v24-accounts.txt":"baithak-private-members.txt";else if(accounts)file=file+".accounts-v24";backend=new Local(file);
  }
  return new ApprovalStore(backend,key);
 }
}
