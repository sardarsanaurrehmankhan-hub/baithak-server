package pk.baithak;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class V24AccountTest{
 static final String A="11111111-1111-4111-8111-111111111111",B="22222222-2222-4222-8222-222222222222",C="33333333-3333-4333-8333-333333333333";
 static String pub(String uuid){return ApprovalStore.hex(ApprovalStore.digest("Baithak account v24:"+uuid)).substring(0,12);}
 static void ok(boolean x,String m){if(!x)throw new AssertionError(m);}
 static void waitFor(OnlineTest.Condition x,String m)throws Exception{OnlineTest.waitFor(x,m);}
 static String verified(String id){return "{\"id\":\""+id+"\",\"role\":\"authenticated\",\"phone_confirmed_at\":\"2026-01-01\",\"user_metadata\":{\"id\":\"evil\"},\"is_anonymous\":false}";}
 static void denied(String json)throws Exception{try{SupabaseVerifier.verifiedUser(json);throw new AssertionError("unverified accepted");}catch(IOException expected){}}
 public static void main(String[] ignored)throws Exception{
  ok(SupabaseVerifier.verifiedUser(verified(A)).equals(A),"verified response");
  denied("{\"user_metadata\":"+verified(A)+"}");denied("{\"id\":\""+A+"\",\"role\":\"authenticated\",\"is_anonymous\":true,\"email_confirmed_at\":\"now\"}");denied("{\"id\":\""+A+"\",\"role\":\"authenticated\"}");
  Path dir=Files.createTempDirectory("baithak24");Path file=dir.resolve("accounts"),legacy=dir.resolve("legacy");
  ApprovalStore old=new ApprovalStore(new ApprovalStore.Local(legacy.toString()),ApprovalTest.ADMIN);
  old.register(PlayerIdentity.generate(),"Legacy");
  ApprovalStore store=new ApprovalStore(new ApprovalStore.Local(file.toString()),ApprovalTest.ADMIN);
  ok(store.list().isEmpty()&&old.list().size()==1,"fresh isolated database");
  AccountVerifier mock=token->{switch(token){case "a":return A;case "b":return B;case "c":return C;default:throw new IOException("bad");}};
  try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,store,mock)){
   SocialTest.Listener al=new SocialTest.Listener(),bl=new SocialTest.Listener(),cl=new SocialTest.Listener(),bad=new SocialTest.Listener();
   try(SocialSession a=SocialTest.connect(server,"account:a","Alice",al);SocialSession b=SocialTest.connect(server,"account:b","Bob",bl);SocialSession c=SocialTest.connect(server,"account:c","Caro",cl);SocialSession unauth=SocialTest.connect(server,"account:forged","Fake",bad)){
    waitFor(()->a.ready&&b.ready&&c.ready&&a.directoryLoaded&&b.directoryLoaded&&c.directoryLoaded&&unauth.closed,"verified connections");
    ok(a.directory.isEmpty()&&b.directory.isEmpty()&&c.directory.isEmpty()&&store.list().size()==3,"no directory of strangers");
    ok(!unauth.ready,"forged token denied");
    a.search(pub(B));waitFor(()->a.searchName.equals("Bob"),"exact ID search");ok(a.searchRelation.equals("NONE"),"stranger");
    a.dm(pub(B),"not friend");waitFor(()->!al.errors.isEmpty(),"nonfriend message rejected");ok(bl.received.isEmpty(),"no leaked message");
    a.friend("SEND",pub(B));waitFor(()->b.requests.size()==1,"incoming request");ok(a.directory.isEmpty()&&b.directory.isEmpty(),"pending not friends");
    b.friend("ACCEPT",pub(A));waitFor(()->a.directory.size()==1&&b.directory.size()==1&&b.requests.isEmpty(),"accepted friend list");ok(c.directory.isEmpty(),"others hidden");
    a.dm(pub(B),OnlineWire.invite(false,"ABCDEFGH2"));waitFor(()->bl.received.contains("recv:"+OnlineWire.invite(false,"ABCDEFGH2")),"friend invite");
    byte[] img=new byte[OnlineWire.PHOTO_BYTES];new Random(3).nextBytes(img);String photo=OnlineWire.b64(img,img.length);
    a.send("PROFILE_SET|Sunny|"+photo);waitFor(()->a.profileName.equals("Sunny")&&a.profilePhoto.equals(photo),"profile saved");
    b.profile(pub(A));waitFor(()->photo.equals(b.profilePictures.get(pub(A))),"friend photo");
    ok(a.selfId.equals(pub(A)),"stable Player ID");ok(store.friends(store.lookupPublic(pub(A)).id,store.lookupPublic(pub(B)).id),"persisted friendship");
    c.profile(pub(A));Thread.sleep(200);ok(c.profilePictures.isEmpty(),"no unsolicited profile");
   }
  }
  ApprovalStore next=new ApprovalStore(new ApprovalStore.Local(file.toString()),ApprovalTest.ADMIN);
  ok(next.lookupPublic(pub(A)).name.equals("Sunny")&&next.friends(next.lookupPublic(pub(A)).id,next.lookupPublic(pub(B)).id),"accounts and friends survive restart");
  try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,next,t->A);SocialSession a=SocialTest.connect(server,"account:new-token","New phone",new SocialTest.Listener())){
   waitFor(()->a.ready&&a.directoryLoaded&&!a.profileName.isEmpty(),"new token same account");ok(a.selfId.equals(pub(A))&&a.profileName.equals("Sunny")&&a.directory.size()==1,"same account across sign in");
  }
  System.out.println("PASS: isolated fresh accounts, verified identity contract, forged token denial, exact ID search, private directory, mutual acceptance, friend-only messages/invitations, durable profile/friendship, stable account on new login.");
 }
}
