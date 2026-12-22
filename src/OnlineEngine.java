package pk.baithak;
import java.security.SecureRandom;
import java.util.*;
/** Authoritative rules, using the same game engines as the Android views. */
final class OnlineEngine {
 final int mode;final LudoGame ludo;final JackarooGame jack;final Game check;final ChessGame chess;final ArenaGame arena;
 final SecureRandom dice=new SecureRandom();
 OnlineEngine(int mode,long seed){this.mode=mode;ludo=OnlineWire.ludo(mode)?new LudoGame(OnlineWire.seats(mode).length-1,OnlineWire.quick(mode),OnlineWire.ludoTeam(mode)):null;jack=OnlineWire.jack(mode)?new JackarooGame(OnlineWire.team(mode),1,seed,OnlineWire.seats(mode)):null;check=mode==6?new Game():null;chess=mode==7?new ChessGame():null;arena=OnlineWire.arena(mode)?new ArenaGame(mode):null;}
 int turn(){return arena!=null?arena.turn:ludo!=null?ludo.turn:jack!=null?jack.turn:check!=null?(check.turn==1?0:2):chess.s.turn==1?0:2;}
 boolean done(){return arena!=null?arena.done():ludo!=null?ludo.winner>=0:jack!=null?jack.winner>=0:check!=null?check.quiet>=80||check.moves().isEmpty():chess.status()!=ChessGame.PLAY;}
 synchronized String accept(int actor,String command){
  if(done()||actor!=turn())return null;
  try{
   String[] a=command.split(" ");
   if(arena!=null){if(arena.play(actor,command))return command;}else if(ludo!=null){
    if(command.equals("ROLL")&&ludo.canRoll()){int v=dice.nextInt(6)+1;ludo.roll(v);return "D "+v;}
    if(command.equals("PASS")&&!ludo.canRoll()&&ludo.actions().isEmpty()){ludo.pass();return "PASS";}
    if(a.length==3&&a[0].equals("L")){int i=Integer.parseInt(a[1]),v=Integer.parseInt(a[2]);if(ludo.canMove(i,v)&&ludo.selectDie(v)){ludo.move(i);return command;}}
   }else if(jack!=null){JackarooGame.Move m=OnlineWire.findJack(jack,command);if(m!=null){jack.play(m);return command;}}
   else if(check!=null&&a.length==2&&a[0].equals("K")){int m=Integer.parseInt(a[1]);if(check.moves().contains(m)){check.play(m);return command;}}
   else if(chess!=null&&a.length==4&&a[0].equals("C")){ChessGame.Move m=new ChessGame.Move(Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]));if(chess.play(m))return command;}
  }catch(RuntimeException ignored){}
  return null;
 }
}
