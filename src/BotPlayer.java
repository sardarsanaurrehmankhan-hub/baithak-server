package pk.baithak;

import java.util.*;

/** Server-side bots choose only legal actions. Their RNG never touches deterministic game RNGs. */
final class BotPlayer {
 private BotPlayer(){}
 static String board(OnlineEngine g, Random r){
  if(g.done())return null;
  if(g.ludo!=null){
   if(g.ludo.canRoll())return "ROLL";
   LudoGame.Action a=g.ludo.chooseAction(r);
   return a==null?"PASS":"L "+a.piece+" "+a.value;
  }
  if(g.jack!=null){
   // Jackaroo's deck is replicated on clients. Never call jack.bot(), which advances its shuffle RNG.
   JackarooGame.Move best=null;double value=-Double.MAX_VALUE;
   for(JackarooGame.Move m:g.jack.legal()){
    double score=g.jack.value(m.after,g.jack.turn)+r.nextDouble()*6;
    if(m.first.type==JackarooGame.BURN)score+=4;
    if(m.first.type==JackarooGame.DISCARD){
     int rank=JackarooGame.rank(m.card);score-=g.jack.openingCard(m.card)?100:rank==7||rank==10||rank==11?60:rank*2;
    }
    if(score>value){best=m;value=score;}
   }
   return best==null?null:OnlineWire.jackMove(best);
  }
  if(g.check!=null){
   int side=g.check.turn;int best=-1;double value=-Double.MAX_VALUE;
   for(int m:g.check.moves()){
    Game after=new Game(g.check);after.play(m);
    double score=-side*after.score(2,-30000,30000)+r.nextDouble()*1.5;
    if(score>value){best=m;value=score;}
   }
   return best<0?null:"K "+best;
  }
  if(g.chess!=null){
   ChessGame.Move m=ChessGame.bot(g.chess.s,1,r);
   return m==null?null:OnlineWire.chessMove(m);
  }
  if(g.arena!=null){
   ArenaGame a=g.arena;ArenaGame.Move best=null;double value=-Double.MAX_VALUE;
   int[] values={0,100,320,330,500,900,20000,100,185};
   // Prefer taking pieces and advancing pawns. Penalize moves that expose a piece to any enemy.
   int seat=a.turn;
   for(ArenaGame.Move m:a.moves(seat)){
    int piece=a.board[m.from],taken=m.taken<0?0:a.board[m.taken],type=ArenaGame.type(piece);
    int src=ArenaGame.view(m.from,seat),dest=ArenaGame.view(m.to,seat);
    double score=(taken==0?0:values[ArenaGame.type(taken)]*1.4)+r.nextDouble()*16;
    if(type==ArenaGame.PAWN||type==ArenaGame.MAN){score+=(src/ArenaGame.SIZE-dest/ArenaGame.SIZE)*8;if(dest/ArenaGame.SIZE==0)score+=a.chess?800:85;}
    score+=12-Math.abs(dest%ArenaGame.SIZE-6.5)-Math.abs(dest/ArenaGame.SIZE-6.5);
    // Probe opponent captures without mutating turn, chain, or any persistent state.
    int oldDest=a.board[m.to];a.board[m.from]=0;if(m.taken>=0)a.board[m.taken]=0;a.board[m.to]=piece;
    try{
     boolean exposed=false;
     for(int enemy:a.seats)if(a.alive[enemy]&&!a.friendly(seat,enemy)){
      for(ArenaGame.Move response:a.moves(enemy))if(response.taken==m.to){exposed=true;break;}
      if(exposed)break;
     }
     if(exposed)score-=values[type]*.82;
    }finally{a.board[m.from]=piece;a.board[m.to]=oldDest;if(m.taken>=0)a.board[m.taken]=taken;}
    if(score>value){best=m;value=score;}
   }
   return best==null?null:best.wire();
  }
  return null;
 }
 static String card(CardMatch g,int seat,Random r){
  if(g.done())return null;
  // Bank uses blind reveals. No bot ever examines the next card or another player's hand.
  if(g.bank())return g.acceptsDraw(seat)?"REVEAL":null;
  if(g.turn!=seat)return null;
  List<Integer> legal=g.legal(seat);
  if(legal.isEmpty()){
   if(g.rang()){
    if(g.switchAvailable(seat)){
     int best=-1,count=-1;for(int c:g.hands[seat])if(CardMatch.rangRank(c)<=8&&!g.matches(c)){
      int n=0;for(int own:g.hands[seat])if(CardMatch.rangColor(own)==CardMatch.rangColor(c))n++;
      if(n>count){best=c;count=n;}
     }if(best>=0)return "SWITCH "+best;
    }
    return "DRAW";
   }
   return null;
  }
  int best=legal.get(0);double score=-Double.MAX_VALUE;
  for(int c:legal){
   double v=r.nextDouble()*2;
   if(g.rang()){
    int color=CardMatch.rangColor(c),rank=CardMatch.rangRank(c);int same=0;
    for(int own:g.hands[seat])if(own!=c&&CardMatch.rangColor(own)==color)same++;
    v+=same*2+((rank==9||rank==11)?5:rank==10?1:0);
   }else if(g.thula()){
    int rank=CardMatch.rank(c);
    // Off-suit discards get rid of high cards; following suit avoids taking the trick.
    v+=g.leadSuit>=0&&CardMatch.suit(c)!=g.leadSuit?rank:-rank;
   }
   if(v>score){score=v;best=c;}
  }
  return "CARD "+best;
 }
}
