package pk.baithak;
import java.util.*;
final class BotTest {
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 static void board(int mode){
  OnlineEngine g=new OnlineEngine(mode,765),mirror=new OnlineEngine(mode,765);Random r=new Random(mode+8);
  for(int i=0;i<(mode==7?8:150)&&!g.done();i++){
   int actor=g.turn();String cmd=BotPlayer.board(g,r);
   ok(cmd!=null,"bot action "+mode);String result=g.accept(actor,cmd);
   ok(result!=null,"bot legal "+mode+" "+cmd);
   if(g.ludo!=null&&result.startsWith("D "))mirror.ludo.roll(Integer.parseInt(result.substring(2)));
   else ok(mirror.accept(actor,result)!=null,"replicate "+mode);
   ok(g.turn()==mirror.turn()&&g.done()==mirror.done(),"replicated turn "+mode);
   if(g.ludo!=null)ok(Arrays.deepEquals(g.ludo.pieces,mirror.ludo.pieces),"replicated Ludo");
   if(g.jack!=null){ok(Arrays.equals(g.jack.pos,mirror.jack.pos),"replicated Jackaroo");ok(Arrays.deepEquals(g.jack.hands,mirror.jack.hands)&&g.jack.deck.equals(mirror.jack.deck),"replicated Jackaroo deck");}
   if(g.check!=null)ok(Arrays.equals(g.check.b,mirror.check.b),"replicated Checkers");
   if(g.arena!=null)ok(Arrays.equals(g.arena.board,mirror.arena.board),"replicated arena");
  }
 }
 static void cards(int mode){
  CardMatch g=new CardMatch(mode,new Random(923));Random r=new Random(mode);
  for(int i=0;i<2000&&!g.done();i++){
   CardMatchTest.inventory(g);
   if(g.bank()){int player=-1;for(int s:g.seats)if(g.acceptsDraw(s)){player=s;break;}ok(player>=0,"Bank reveal available");ok(g.accept(player,BotPlayer.card(g,player,r)),"legal Bank bot");}
   else{int s=g.turn;String cmd=BotPlayer.card(g,s,r);ok(cmd!=null&&g.accept(s,cmd),"legal card "+mode+" "+cmd);}
  }
  CardMatchTest.inventory(g);if(!g.thula())ok(g.done(),"card game completes "+mode);
 }
 static void room(int mode)throws Exception{
  try(OnlineRoomServer server=new OnlineRoomServer(0,false);CardMatchTest.Client human=new CardMatchTest.Client(server.port())){
   server.botDelayMs=10;human.write("CREATE5|"+mode+"|Player");String code=CardMatchTest.fields(human.until("WELCOME|"))[1];ok(human.until("BOT_SEATS|").equals("BOT_SEATS|0"),"empty bots");
   human.write("BOT|FILL_START");int mask=0;for(int s:OnlineWire.seats(mode))if(s!=0)mask|=1<<s;
   ok(human.until("BOT_SEATS|").equals("BOT_SEATS|"+mask),"filled bots "+mode);
   String start=human.until("START|");
   if(OnlineWire.cards(mode)){
    String state=human.until("CARD_STATE|");Random r=new Random(13);
    for(int i=0;i<30;i++){
     String[] f=CardMatchTest.fields(state);
     if(!f[3].equals("-1")||!f[4].equals("-1"))break;
     if(OnlineWire.bank(mode)){if(f[9].equals("1"))human.write("PLAY|REVEAL");}
     else if(f[2].equals("0")){String cmd=f[8].isEmpty()?"DRAW":"CARD "+f[8].split(",")[0];human.write("PLAY|"+cmd);}
     String next=human.until("CARD_STATE|");String[] nf=CardMatchTest.fields(next);
     if(OnlineWire.bank(mode)?!nf[6].isEmpty():!f[2].equals("0"))return;
     state=next;
    }
    throw new AssertionError("No card bot progress "+mode);
   }else{
    OnlineEngine mirror=new OnlineEngine(mode,Long.parseLong(start.substring(6)));Random r=new Random(1);
    for(int i=0;i<30&&!mirror.done();i++){
     int actor=mirror.turn();if(actor==0)human.write("PLAY|"+BotPlayer.board(mirror,r));
     String[] a=CardMatchTest.fields(human.until("ACTION|"));ok(Integer.parseInt(a[2])==actor,"legal network actor");
     if(actor!=0)return;
     if(mirror.ludo!=null&&a[3].startsWith("D "))mirror.ludo.roll(Integer.parseInt(a[3].substring(2)));
     else ok(mirror.accept(actor,a[3])!=null,"network sync");
    }
    throw new AssertionError("No board bot progress "+mode);
   }
  }
 }
 static void mixed()throws Exception{
  try(OnlineRoomServer server=new OnlineRoomServer(0,false);CardMatchTest.Client a=new CardMatchTest.Client(server.port());CardMatchTest.Client b=new CardMatchTest.Client(server.port())){
   a.write("CREATE5|1|Owner");String code=CardMatchTest.fields(a.until("WELCOME|"))[1];a.until("BOT_SEATS|");
   a.write("BOT|ADD:2");ok(a.until("BOT_SEATS|").equals("BOT_SEATS|4"),"add bot");
   a.write("BOT|REMOVE:2");ok(a.until("BOT_SEATS|").equals("BOT_SEATS|0"),"remove bot");
   b.write("JOIN5|"+code+"|Friend");b.until("WELCOME|");b.until("BOT_SEATS|");a.until("BOT_SEATS|");
   b.write("BOT|FILL_START");ok(b.until("ROOM_NOTE|").contains("Only"),"guest cannot manage bots");
   try(CardMatchTest.Client old=new CardMatchTest.Client(server.port())){old.write("JOIN3|"+code+"|Old");ok(old.until("FAIL|").contains("Update"),"old client gate");}
   a.write("BOT|FILL_START");ok(a.until("BOT_SEATS|").equals("BOT_SEATS|6"),"two humans two bots");a.until("START|");b.until("START|");
  }
 }
 public static void main(String[] args)throws Exception{
  for(int mode:OnlineWire.SELECTABLE){if(OnlineWire.cards(mode))cards(mode);else board(mode);room(mode);System.out.println("BOT PASS "+OnlineWire.MODES[mode]);}
  mixed();System.out.println("PASS: 28 bot modes; legal moves, game state synchronization, real sockets and mixed rooms.");
 }
}
