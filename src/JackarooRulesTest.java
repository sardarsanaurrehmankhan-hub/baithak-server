package pk.baithak;
import java.util.*;
import static pk.baithak.JackarooGame.*;
final class JackarooRulesTest{
 static void ok(boolean v,String message){if(!v)throw new AssertionError(message);}
 static void clear(JackarooGame g,int seat,int card){Arrays.fill(g.pos,YARD);g.turn=seat;g.hands[seat].clear();g.hands[seat].add(card);g.winner=-1;}
 static Move move(JackarooGame g,int card,int source,int target){for(Move m:g.forCard(card))if(m.first.type==SWAP&&m.first.piece==source&&m.first.other==target)return m;return null;}
 static void swap(){
  for(int seat=0;seat<4;seat++){
   JackarooGame g=new JackarooGame(true,1,67);int source=seat*4,enemy=((seat+1)%4)*4;clear(g,seat,10);
   g.pos[source]=0;g.pos[enemy]=15;
   Move m=move(g,10,source,enemy);ok(m!=null,"own start marble can swap "+seat);
   ok(track(source,m.after[source])==track(enemy,15)&&track(enemy,m.after[enemy])==track(source,0),"exchange physical positions");
   g.pos[enemy]=0;ok(move(g,10,source,enemy)!=null,"other start pocket is also on the shared track");
   g.pos[enemy]=HOME;ok(move(g,10,source,enemy)==null,"finish lane protected");
   g.pos[enemy]=YARD;ok(move(g,10,source,enemy)==null,"yard excluded");
   g.pos[enemy]=15;g.pos[source]=HOME;ok(move(g,10,source,enemy)==null,"cannot swap out of finish");
  }
 }
 static void finish(){
  for(int seat=0;seat<4;seat++){
   JackarooGame g=new JackarooGame(true,1,71);int src=seat*4,enemy=((seat+1)%4)*4;clear(g,seat,2);
   g.pos[src]=GATE-2;g.pos[enemy]=relative(enemy,track(src,GATE));Step enter=g.walk(src,3,g.pos);ok(enter.dest==HOME,"gate geometry");
   ok(g.apply(g.pos,enter,false,false)==null,"opponent at gate blocks ordinary finish "+seat);
   g.pos[src]=GATE-12;Step king=g.walk(src,13,g.pos);ok(king.dest==HOME,"king reaches finish");
   ok(g.apply(g.pos,king,true,false)==null,"king cannot sweep across occupied gate "+seat);
   g.pos[src]=GATE-2;g.pos[enemy]=YARD;g.pos[src+1]=GATE;
   ok(g.apply(g.pos,enter,false,false)==null,"own marble blocks entrance");g.pos[src+1]=HOME;
   ok(g.apply(g.pos,enter,false,false)==null,"first safety cell blocks entry");
   g.pos[src+1]=YARD;ok(g.apply(g.pos,enter,false,false)[src]==HOME,"clear gate permits finish");
   g.pos[src]=GATE;ok(g.apply(g.pos,g.walk(src,1,g.pos),false,false)[src]==HOME,"gate occupant can enter");
   g.pos[src]=GATE-2;g.pos[enemy]=relative(enemy,track(src,GATE));
   Step land=g.walk(src,2,g.pos);int[] landed=g.apply(g.pos,land,false,false);ok(landed!=null&&landed[enemy]==YARD&&landed[src]==GATE,"legal exact landing still captures");
   // No split-seven candidate may use an occupied finish gate; both substeps check apply().
   clear(g,seat,6);g.pos[src]=GATE-2;g.pos[src+1]=20;g.pos[enemy]=relative(enemy,track(src,GATE));
   for(Move m:g.forCard(6))ok(m.after[src]<HOME,"split seven cannot jump occupied gate");
   // Other players' start pockets retain ordinary movement protection.
   g.pos[src]=relative(src,Math.floorMod(track(enemy,0)-1,LOOP));g.pos[enemy]=0;g.pos[src+1]=YARD;
   ok(g.apply(g.pos,g.walk(src,2,g.pos,true),false,true)==null,"cannot cross occupied start pocket");
  }
 }
 static void protocol()throws Exception{
  try(OnlineRoomServer s=new OnlineRoomServer(0,false)){
   try(CardMatchTest.Client old=new CardMatchTest.Client(s.port())){old.write("CREATE4|4|Old");ok(old.until("FAIL|").contains("Update"),"legacy Jackaroo rule gate");}
   try(CardMatchTest.Client fresh=new CardMatchTest.Client(s.port())){fresh.write("CREATE5|4|New");String code=CardMatchTest.fields(fresh.until("WELCOME|"))[1];fresh.until("BOT_SEATS|");
    try(CardMatchTest.Client old=new CardMatchTest.Client(s.port())){old.write("JOIN4|"+code+"|Old");ok(old.until("FAIL|").contains("Update"),"old client cannot join updated match");}
    fresh.write("BOT|FILL_START");ok(fresh.until("BOT_SEATS|").equals("BOT_SEATS|4"),"bot seat remains available");fresh.until("START|");
   }
   try(CardMatchTest.Client old=new CardMatchTest.Client(s.port())){old.write("CREATE4|0|OldLudo");old.until("WELCOME|");}
  }
 }
 public static void main(String[] args)throws Exception{swap();finish();protocol();System.out.println("PASS: start-pocket swaps, all four finish gates, King and split-seven blocking, clear finish entry, and version compatibility.");}
}
