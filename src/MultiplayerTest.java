package pk.baithak;
import java.util.*;
import java.io.*;
final class MultiplayerTest{
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 static void seatList(){
  HashSet<Integer> all=new HashSet<>();for(int[] family:OnlineWire.GAME_MODES){ok(family.length==4,"four modes");for(int i=0;i<4;i++){int m=family[i];ok(all.add(m),"unique mode");ok(OnlineWire.seats(m).length==new int[]{2,4,3,4}[i],"seat count "+m);ok(OnlineWire.team(m)==(i==1),"team "+m);}}
  ok(all.size()==28,"28 selectable modes");
 }
 static void arena(){
  for(int m=16;m<=21;m++){
   ArenaGame g=new ArenaGame(m),mirror=new ArenaGame(m);Random r=new Random(m);
   for(int s:g.seats)for(int a=0;a<ArenaGame.N;a++)ok(ArenaGame.inverse(ArenaGame.view(a,s),s)==a,"rotations");
   for(int i=0;i<120&&!g.done();i++){List<ArenaGame.Move> moves=g.moves(g.turn);ok(!moves.isEmpty(),"legal turn "+m);ArenaGame.Move play=moves.get(r.nextInt(moves.size()));ok(!g.play(g.next(g.turn),play.wire()),"reject wrong actor");int t=g.turn;ok(g.play(t,play.wire())&&mirror.play(t,play.wire()),"accept legal move");ok(Arrays.equals(g.board,mirror.board)&&g.turn==mirror.turn&&g.winner==mirror.winner,"synchronization");}
  }
  ArenaGame c=new ArenaGame(19);Arrays.fill(c.board,0);c.board[6+8*14]=ArenaGame.piece(0,ArenaGame.ROOK);c.board[6+6*14]=ArenaGame.piece(2,ArenaGame.KING);c.board[9+8*14]=ArenaGame.piece(3,ArenaGame.KING);ok(!c.play(0,"A "+(6+8*14)+" "+(6+6*14)),"no team capture");ok(c.play(0,"A "+(6+8*14)+" "+(9+8*14)),"capture enemy king");ok(!c.alive[3],"king elimination");
  ArenaGame k=new ArenaGame(18);Arrays.fill(k.board,0);k.board[5+9*14]=ArenaGame.piece(0,ArenaGame.MAN);k.board[6+8*14]=ArenaGame.piece(3,ArenaGame.MAN);k.board[8+6*14]=ArenaGame.piece(2,ArenaGame.MAN);k.board[4+5*14]=ArenaGame.piece(1,ArenaGame.MAN);ok(k.moves(0).size()==1,"mandatory capture");ok(k.play(0,"A "+(5+9*14)+" "+(7+7*14)),"first jump");ok(k.turn==0&&k.chain>=0,"chain retains turn");ok(k.play(0,"A "+(7+7*14)+" "+(9+5*14)),"second jump");
 }
 static void races(){
  for(int mode:new int[]{0,8,13,1,4,5,14,15}){OnlineEngine g=new OnlineEngine(mode,765),mirror=new OnlineEngine(mode,765);Random r=new Random(mode);
   for(int i=0;i<500&&!g.done();i++){int actor=g.turn();String cmd;if(g.ludo!=null){List<LudoGame.Action> a=g.ludo.actions();if(g.ludo.canRoll())cmd="ROLL";else if(a.isEmpty())cmd="PASS";else{LudoGame.Action v=a.get(r.nextInt(a.size()));cmd="L "+v.piece+" "+v.value;}}
    else {List<JackarooGame.Move> a=g.jack.legal();ok(!a.isEmpty(),"legal jack turn");cmd=OnlineWire.jackMove(a.get(r.nextInt(a.size())));}
    ok(g.accept(OnlineWire.seats(mode)[0]==actor?OnlineWire.seats(mode)[1]:OnlineWire.seats(mode)[0],cmd)==null,"wrong actor");
    String result=g.accept(actor,cmd);ok(result!=null,"race action");
    if(g.ludo!=null){if(result.startsWith("D "))mirror.ludo.roll(Integer.parseInt(result.substring(2)));else ok(mirror.accept(actor,result)!=null,"ludo mirror action");ok(Arrays.deepEquals(g.ludo.pieces,mirror.ludo.pieces)&&g.turn()==mirror.turn(),"ludo mirror");}
    else{ok(mirror.accept(actor,result)!=null,"jack mirror");ok(Arrays.equals(g.jack.pos,mirror.jack.pos)&&g.turn()==mirror.turn(),"jack mirror");}
   }
  }
 }
 static void rooms()throws Exception{
  for(int[] family:OnlineWire.GAME_MODES)for(int mode:family){
   try(OnlineRoomServer server=new OnlineRoomServer(0,false)){
    ArrayList<CardMatchTest.Client> clients=new ArrayList<>();
    try{CardMatchTest.Client a=new CardMatchTest.Client(server.port());clients.add(a);a.write("CREATE5|"+mode+"|A");String code=CardMatchTest.fields(a.until("WELCOME|"))[1];int count=OnlineWire.seats(mode).length;
     if(OnlineWire.newProtocol(mode)){try(CardMatchTest.Client old=new CardMatchTest.Client(server.port())){old.write("JOIN2|"+code+"|Old");ok(old.until("FAIL|").contains("Update"),"version gate");}}
     for(int i=1;i<count;i++){CardMatchTest.Client b=new CardMatchTest.Client(server.port());clients.add(b);b.write("JOIN5|"+code+"|P"+i);b.until("WELCOME|");}
     for(CardMatchTest.Client b:clients)b.until("START|");
     if(OnlineWire.cards(mode))for(CardMatchTest.Client b:clients)b.until("CARD_STATE|");
    }finally{for(CardMatchTest.Client b:clients)b.close();}
   }
  }
 }
 public static void main(String[] args)throws Exception{seatList();arena();races();rooms();System.out.println("PASS: all 28 modes, exact seats, team rules, arena moves/rotation, synchronized races, modern room protocol.");}
}
