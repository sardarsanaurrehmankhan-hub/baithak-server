package pk.baithak;
import java.util.*;
import java.nio.file.*;
public final class V23FeatureTest {
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void waitFor(OnlineTest.Condition c,String s)throws Exception{OnlineTest.waitFor(c,s);}
 static void teams(){
  LudoGame g=new LudoGame(3,false,true);ok(g.allied(0,2)&&!g.allied(0,1),"opposite partners");
  g.pieces[0][0]=5;int target=LudoGame.track(0,10);int partner=(target-LudoGame.START[2]+52)%52;g.pieces[2][0]=partner;g.pieces[2][1]=partner;
  g.roll(5);ok(g.canMove(0),"partner block");LudoGame.Move m=g.move(0);ok(m.captured==0&&g.pieces[2][0]==partner,"partner capture");
  g=new LudoGame(3,false,true);g.pieces[0]=new int[]{56,56,56,55};g.roll(1);g.move(3);ok(g.winner<0&&g.turn==3,"one player done not team win");
  g.turn=2;g.pieces[2]=new int[]{56,56,56,55};g.roll(1);g.move(3);ok(g.won(0)&&g.won(2)&&!g.won(1),"both partners win");
  g=new LudoGame(3,false,true);g.pieces[0]=new int[]{56,56,56,56};g.turn=1;g.finishTurn();ok(g.turn==3,"completed partner skipped");
  ok(Arrays.equals(OnlineWire.SELECTABLE,new int[]{0,8,4,5,6,7}),"only six new-game options");
 }
 static OnlineSession game(OnlineRoomServer serv,String token,int mode,String code,OnlineTest.Listener l){OnlineSession s=new OnlineSession("ws://127.0.0.1:"+serv.port()+"/ws",mode,code,"Player",token,l);s.connect();return s;}
 public static void main(String[] args)throws Exception{
  teams();Path path=Files.createTempFile("baithak-v23",".db");Files.deleteIfExists(path);String a=PlayerIdentity.generate(),b=PlayerIdentity.generate(),c=PlayerIdentity.generate(),aid=ApprovalStore.id(a),bid=ApprovalStore.id(b);String roomCode;
  byte[] image=new byte[OnlineWire.PHOTO_BYTES];new Random(23).nextBytes(image);String photo=OnlineWire.b64(image,image.length);ok(OnlineWire.validPhoto(photo),"valid thumbnail");
  try{
   ApprovalStore st=new ApprovalStore(new ApprovalStore.Local(path.toString()),ApprovalTest.ADMIN);
   for(String token:new String[]{a,b,c}){st.register(token,"Player");st.change(ApprovalStore.id(token),ApprovalStore.APPROVED);}
   try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,st)){
    SocialTest.Listener al=new SocialTest.Listener(),bl=new SocialTest.Listener();
    try(SocialSession sa=SocialTest.connect(server,a,"Player",al);SocialSession sb=SocialTest.connect(server,b,"Player",bl)){
     waitFor(()->sa.ready&&sb.ready&&sa.directoryLoaded&&sb.directoryLoaded,"social");
     sa.send("PROFILE_SET|Sunny|"+photo);waitFor(()->sa.profileName.equals("Sunny")&&sa.profilePhoto.equals(photo),"saved profile");
     sb.profile(aid.substring(0,12));waitFor(()->photo.equals(sb.profilePictures.get(aid.substring(0,12))),"friend avatar");
     ok(st.approved(aid)&&st.get(aid).name.equals("Sunny"),"approval ID preserved");
     sa.send("VOICE_CREATE|Sunny room");waitFor(()->sa.voiceReady()&&!sa.myCode.isEmpty(),"voice room");roomCode=sa.myCode;
     sa.send("VOICE_LOCK|"+roomCode+"|1");waitFor(()->sa.ownLocked&&sa.voiceLocked,"voice lock");
     sa.dm(bid.substring(0,12),OnlineWire.invite(true,roomCode));waitFor(()->bl.received.contains("recv:"+OnlineWire.invite(true,roomCode)),"voice invitation chat");
     sb.send("VOICE_JOIN|"+roomCode);waitFor(()->!bl.errors.isEmpty(),"locked voice rejected");ok(!sb.voiceReady(),"locked room bypass");
     bl.errors.clear();sb.send("VOICE_LOCK|"+roomCode+"|0");waitFor(()->!bl.errors.isEmpty(),"non-owner unlock denied");
     sa.send("VOICE_LOCK|"+roomCode+"|0");waitFor(()->!sa.ownLocked,"voice unlock");sb.send("VOICE_JOIN|"+roomCode);waitFor(()->sb.voiceReady(),"voice invite works");
     sa.send("VOICE_LOCK|"+roomCode+"|1");waitFor(()->sa.ownLocked&&sb.voiceLocked,"existing member retained");ok(sb.voiceReady(),"lock kicked existing guest");
     try(OnlineSession ga=game(server,a,8,"",new OnlineTest.Listener())){
      waitFor(()->ga.owner==ga.seat&&ga.seat>=0,"ludo game owner");ga.lock(true);waitFor(()->ga.roomLocked,"game lock");
      sa.dm(bid.substring(0,12),OnlineWire.invite(false,ga.code));waitFor(()->bl.received.contains("recv:"+OnlineWire.invite(false,ga.code)),"game invitation chat");
      try(OnlineSession gb=game(server,b,-1,ga.code,new OnlineTest.Listener())){waitFor(()->gb.closed,"locked game denied");ok(gb.problem.contains("locked"),"locked game reason");}
      ga.lock(false);waitFor(()->!ga.roomLocked,"game unlock");
      try(OnlineSession gb=game(server,b,-1,ga.code,new OnlineTest.Listener())){
       waitFor(()->gb.seat>=0&&photo.equals(gb.avatars[ga.seat]),"game profile image");
       gb.send("LOCK|1");waitFor(()->!gb.roomNotice.isEmpty(),"non-owner game lock denied");ok(!ga.roomLocked,"nonowner locked game");
       ga.lock(true);waitFor(()->ga.roomLocked&&gb.roomLocked,"game lock broadcast");ok(!gb.closed,"existing game member retained");
      }
     }
    }
   }
   ApprovalStore reopened=new ApprovalStore(new ApprovalStore.Local(path.toString()),ApprovalTest.ADMIN);
   ok(reopened.voiceRoom(roomCode).locked,"voice lock durable");ok(reopened.get(aid).photo.equals(photo)&&reopened.get(aid).name.equals("Sunny"),"profile durable");
   try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,reopened);SocialSession sa=SocialTest.connect(server,a,"Player",new SocialTest.Listener())){
    waitFor(()->sa.ready&&sa.myCode.equals(roomCode)&&sa.ownLocked,"lock state reloaded");sa.send("VOICE_JOIN|"+roomCode);waitFor(()->sa.voiceReady(),"locked owner can re-enter");
   }
   System.out.println("PASS: true Ludo 2v2 partner rules, mode list, game and voice locks, owner authorization, chat invitations, profile rename/photo, avatar relay, durable voice lock/profile and unchanged approval ID.");
  }finally{Files.deleteIfExists(path);}
 }
}
