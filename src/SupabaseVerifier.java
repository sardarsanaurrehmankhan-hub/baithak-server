package pk.baithak;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Validate account credentials with Supabase Auth over HTTPS, never trust client JWT claims. */
final class SupabaseVerifier implements AccountVerifier{
 final String base,publicKey;
 SupabaseVerifier(String base,String key)throws IOException{
  try{URI u=URI.create(base);if(!"https".equals(u.getScheme())||u.getHost()==null||!u.getHost().endsWith(".supabase.co")||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/"))||u.getPort()!=-1)throw new IllegalArgumentException();}
  catch(Exception e){throw new IOException("Invalid Supabase auth URL");}
  if(key==null||key.length()>3000||!key.matches("[A-Za-z0-9_.-]+")||!(key.startsWith("sb_publishable_")||anonKey(key)))throw new IOException("Set only a Supabase publishable or anon key, never the secret key");
  this.base=base.replaceAll("/+$","");publicKey=key;
 }
 static boolean anonKey(String key){try{String[] p=key.split("\\.");return p.length==3&&"anon".equals(str(top(new String(Base64.getUrlDecoder().decode(p[1]),StandardCharsets.UTF_8)).get("role")));}catch(Exception e){return false;}}
 static SupabaseVerifier fromEnv()throws IOException{return new SupabaseVerifier(System.getenv("BAITHAK_DB_URL"),System.getenv("BAITHAK_AUTH_PUBLIC_KEY"));}
 String config(){return "{\"url\":\""+base+"\",\"key\":\""+publicKey+"\"}";}
 public String verify(String token)throws IOException{
  if(token==null||token.length()>3800||!token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))throw new IOException("Invalid account session");
  HttpURLConnection c=(HttpURLConnection)new URL(base+"/auth/v1/user").openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestProperty("apikey",publicKey);c.setRequestProperty("Authorization","Bearer "+token);
  try{if(c.getResponseCode()!=200)throw new IOException("Account session rejected");
   try(InputStream in=c.getInputStream()){return verifiedUser(new String(ApprovalStore.readLimited(in,64000),StandardCharsets.UTF_8));}
  }finally{c.disconnect();}
 }
 static String verifiedUser(String json)throws IOException{
  Map<String,String> m=top(json);String id=str(m.get("id"));
  if(id==null||!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")||!"authenticated".equals(str(m.get("role")))||"true".equals(m.get("is_anonymous"))||
    (str(m.get("email_confirmed_at"))==null&&str(m.get("phone_confirmed_at"))==null))throw new IOException("Verified account required");
  return id;
 }
 // Reads top-level raw value tokens only. Nested metadata is never trusted as a user ID.
 static String str(String raw){if(raw==null||raw.length()<2||raw.charAt(0)!='"'||raw.charAt(raw.length()-1)!='"')return null;String s=raw.substring(1,raw.length()-1);return s.indexOf('\\')>=0?null:s;}
 static Map<String,String> top(String text)throws IOException{
  Map<String,String> map=new HashMap<>();int i=space(text,0);if(i>=text.length()||text.charAt(i++)!='{')throw new IOException("Invalid auth JSON");
  while(true){i=space(text,i);if(i>=text.length())throw new IOException("Invalid auth JSON");if(text.charAt(i)=='}')return map;
   int end=stringEnd(text,i);String k=str(text.substring(i,end));i=space(text,end);if(k==null||i>=text.length()||text.charAt(i++)!=':')throw new IOException("Invalid auth JSON");
   i=space(text,i);end=valueEnd(text,i);if(map.put(k,text.substring(i,end).trim())!=null)throw new IOException("Duplicate auth field");i=space(text,end);
   if(i>=text.length())throw new IOException("Invalid auth JSON");if(text.charAt(i)=='}')return map;if(text.charAt(i++)!=',')throw new IOException("Invalid auth JSON");
  }
 }
 static int space(String s,int i){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;return i;}
 static int stringEnd(String s,int i)throws IOException{if(i>=s.length()||s.charAt(i++)!='"')throw new IOException("Invalid auth JSON");while(i<s.length()){char c=s.charAt(i++);if(c=='\\'){i++;continue;}if(c=='"')return i;}throw new IOException("Invalid auth JSON");}
 static int valueEnd(String s,int i)throws IOException{
  if(i>=s.length())throw new IOException("Invalid auth JSON");char first=s.charAt(i);if(first=='"')return stringEnd(s,i);
  if(first=='{'||first=='['){int depth=0;for(int p=i;p<s.length();){char c=s.charAt(p);if(c=='"'){p=stringEnd(s,p);continue;}if(c=='{'||c=='[')depth++;if(c=='}'||c==']')if(--depth==0)return p+1;p++;}throw new IOException("Invalid auth JSON");}
  int p=i;while(p<s.length()&&s.charAt(p)!=','&&s.charAt(p)!='}')p++;if(p==i)throw new IOException("Invalid auth JSON");return p;
 }
}
