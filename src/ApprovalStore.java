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
  final String id,name,status;final long created;
  Member(String id,String name,String status,long created){this.id=id;this.name=name;this.status=status;this.created=created;}
 }
 interface Backend {byte[] load()throws IOException;void save(byte[] data)throws IOException;}
 final Backend backend;final byte[] adminDigest;
 private Map<String,Member> members;private boolean healthy=true;
 private long rateStart;private int requests;
 ApprovalStore(Backend b,String adminPassword)throws IOException{
  if(adminPassword==null||adminPassword.length()<32)throw new IOException("Set BAITHAK_ADMIN_KEY to at least 32 random characters");
  backend=b;adminDigest=digest(adminPassword);members=decode(b.load());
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
  Map<String,Member> next=new LinkedHashMap<>(members);next.put(id,new Member(id,m.name,status,m.created));commit(next);
 }
 void recover()throws IOException{if(!healthy){members=decode(backend.load());healthy=true;}}
 void commit(Map<String,Member> next)throws IOException{try{backend.save(encode(next));members=next;}catch(IOException ex){healthy=false;throw ex;}}
 static boolean validStatus(String s){return Arrays.asList(PENDING,APPROVED,REJECTED,BLOCKED,REMOVED).contains(s);}
 static byte[] encode(Map<String,Member> all){
  StringBuilder b=new StringBuilder("BAITHAK1\n");
  for(Member m:all.values())b.append(m.id).append('\t').append(m.status).append('\t').append(m.created).append('\t').append(hex(m.name.getBytes(StandardCharsets.UTF_8))).append('\n');
  return b.toString().getBytes(StandardCharsets.UTF_8);
 }
 static Map<String,Member> decode(byte[] b)throws IOException{
  LinkedHashMap<String,Member> m=new LinkedHashMap<>();if(b.length==0)return m;
  String[] lines=new String(b,StandardCharsets.UTF_8).split("\n");
  if(!lines[0].equals("BAITHAK1"))throw new IOException("Invalid approval snapshot");
  for(int i=1;i<lines.length;i++){String[] f=lines[i].split("\t",-1);if(f.length!=4||!validId(f[0])||!validStatus(f[1]))throw new IOException("Invalid approval snapshot row");try{m.put(f[0],new Member(f[0],OnlineWire.name(new String(unhex(f[3]),StandardCharsets.UTF_8)),f[1],Long.parseLong(f[2])));}catch(RuntimeException e){throw new IOException("Invalid approval snapshot row",e);}}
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
  final String endpoint,key;
  Remote(String base,String key)throws IOException{
   if(base==null||key==null||key.isEmpty())throw new IOException("Cloud approval store is not configured");
   try{URL u=new URL(base);if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||u.getQuery()!=null||u.getRef()!=null)throw new IOException("Approval store needs HTTPS");}catch(MalformedURLException e){throw new IOException("Invalid approval store URL");}
   this.endpoint=base.replaceAll("/+$","")+"/rest/v1/baithak_approval_state?id=eq.1&select=snapshot";this.key=key;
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
   URL url=new URL(endpoint.substring(0,endpoint.indexOf("/rest/v1/"))+"/rest/v1/rpc/baithak_save_approval");
   HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestMethod("POST");c.setRequestProperty("apikey",key);if(!key.startsWith("sb_secret_"))c.setRequestProperty("Authorization","Bearer "+key);c.setRequestProperty("Content-Type","application/json");c.setDoOutput(true);
   byte[] body=("{\"new_snapshot\":\""+val+"\"}").getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(body.length);
   try{try(OutputStream out=c.getOutputStream()){out.write(body);}if(c.getResponseCode()!=200)throw new IOException("Approval database save failed");try(InputStream in=c.getInputStream()){String response=new String(readLimited(in,400000),StandardCharsets.UTF_8).trim();if(!response.equals("\""+val+"\""))throw new IOException("Approval database save not confirmed");}}finally{c.disconnect();}
  }
 }
 static ApprovalStore fromEnv()throws IOException{
  String key=System.getenv("BAITHAK_ADMIN_KEY"),remote=System.getenv("BAITHAK_DB_URL"),dbKey=System.getenv("BAITHAK_DB_KEY"),file=System.getenv("BAITHAK_APPROVAL_FILE");
  Backend backend;if(remote!=null&&!remote.isEmpty())backend=new Remote(remote,dbKey);else{
   if("true".equalsIgnoreCase(System.getenv("RENDER")))throw new IOException("Render needs durable approval database; set BAITHAK_DB_URL and BAITHAK_DB_KEY");
   if(file==null||file.isEmpty())file="baithak-private-members.txt";backend=new Local(file);
  }
  return new ApprovalStore(backend,key);
 }
}
