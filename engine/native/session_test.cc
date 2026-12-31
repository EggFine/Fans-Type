// Types on the compiled dictionary. Usage: session_test <shared directory> <empty user directory>
#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <memory>
#include <thread>
#include <vector>

#include "session.h"

namespace {
std::vector<std::string> Split(const std::string& text) {
  std::vector<std::string> parts;
  for (size_t start = 0, end; (end = text.find('\0', start)) != std::string::npos; start = end + 1)
    parts.push_back(text.substr(start, end - start));
  return parts;
}

void Expect(const std::string& what, const std::string& actual, const std::string& expected) {
  std::cout << (actual == expected ? "ok   " : "FAIL ") << what << ": " << actual << std::endl;
  if (actual == expected) return;
  std::cout << "     expected: " << expected << std::endl;
  std::exit(1);
}

std::vector<std::string> Type(Session& session, const std::string& keys) {
  for (char key : keys) session.Process(key);
  return Split(session.Output(20));
}

constexpr int kReturn = 0xff0d, kBackSpace = 0xff08;
}  // namespace

int main(int, char* argv[]) {
  std::unique_ptr<Session> session(Session::Open(argv[1], argv[2], "fanstype", 0));
  if (!session) return std::cout << "FAIL the engine does not start" << std::endl, 1;

  auto out = Type(*session, "nihao");
  Expect("composition", out.at(1), "ni hao");
  Expect("first candidate", out.at(2), "你好");
  session->Select(0);
  Expect("chosen", Split(session->Output(1)).at(0), "你好");

  Expect("sentence", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  out = Type(*session, "nidaogongsilema");
  Expect("a second guess at the sentence", out.at(3), "你到公司了吗");
  session->Clear();
  Expect("correction", Type(*session, "zhogn").at(2), "中");
  session->Clear();
  Expect("English word", Type(*session, "hello").at(2), "hello");
  session->Process(kReturn);
  Expect("Enter commits the letters", Split(session->Output(1)).at(0), "hello");
  Type(*session, "ni");
  session->Process(kBackSpace);
  Expect("Backspace", Split(session->Output(1)).at(1), "n");
  session->Clear();
  Expect("a comma ends the word", Type(*session, "nihao,").at(0), "你好，");
  session->Process(kBackSpace);
  session->Clear();
  Type(*session, "xiexie");
  session->Commit();
  Expect("commit", Split(session->Output(1)).at(0), "谢谢");

  for (char key : std::string("3.14")) session->Process(key);
  Expect("decimal point", Split(session->Output(1)).at(0), ".");
  session->Clear();

  auto offers = [&](const std::string& keys, const std::string& word) {
    auto out = Type(*session, keys);
    session->Clear();
    return std::find(out.begin() + 2, out.end(), word) != out.end() ? "offered" : "missing";
  };

  // Learning: something that is not the first choice moves up once chosen, and is still there after a restart
  auto before = Type(*session, "shishi");
  session->SetPrivate(true);
  session->Select(3);
  Expect("private choice", Split(session->Output(0)).at(0), before.at(5));
  Expect("is not learned", Type(*session, "shishi").at(2), before.at(2));
  session->Clear();
  session->SetPrivate(false);
  Type(*session, "shishi");
  session->Select(3);
  session->Output(0);
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("learned", Type(*session, "shishi").at(2), before.at(5));

  // Forgetting: back to the old order, also after a restart
  Expect("the learned word is known as such", session->IsLearned(0) ? "learned" : "not learned", "learned");
  Expect("the next one is not", session->IsLearned(1) ? "learned" : "not learned", "not learned");
  session->Forget(0);
  Expect("the word goes on after forgetting", Split(session->Output(1)).at(1), "shi shi");
  Expect("forgotten", Split(session->Output(1)).at(2), before.at(2));
  Expect("still in the dictionary", offers("shishi", before.at(5)), "offered");
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("forgotten for good", Type(*session, "shishi").at(2), before.at(2));
  Expect("nothing learned is left", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  // A sentence teaches its words as well
  Type(*session, "kaihui");
  Expect("not learned before", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  Type(*session, "jintianwanshangkaihui");
  session->Select(0);
  Expect("sentence with a word to learn", Split(session->Output(0)).at(0), "今天晚上开会");
  session->Flush();
  Expect("its last word", Type(*session, "kaihui").at(2), "开会");
  Expect("is learned from it", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->Forget(0);
  Expect("and forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  // Holding the emoji of a learned word must not forget the word
  out = Type(*session, "daxiao");
  const auto word = std::find(out.begin() + 2, out.end(), "大笑") - out.begin() - 2;
  session->Select(static_cast<int>(word));
  session->Output(0);
  session->Flush();
  out = Type(*session, "daxiao");
  Expect("a word with an emoji", out.at(2), "大笑");
  Expect("the word is learned", session->IsLearned(0) ? "learned" : "not learned", "learned");
  Expect("its emoji is not", session->IsLearned(1) ? "learned" : "not learned", "not learned");
  session->Clear();
  // A phrase that the dictionary does not have, put together from its parts
  Type(*session, "fantaipu");
  std::string made;
  for (int part = 0; part < 3 && made.empty(); part++) {
    session->Select(0);
    made = Split(session->Output(0)).at(0);
  }
  session->Flush();
  Expect("a new phrase is offered whole", Type(*session, "fantaipu").at(2), made);
  Expect("because it was learned", session->IsLearned(0) ? "learned" : "not learned", "learned");
  session->Forget(0);
  Expect("and can be forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();

  // Fuzzy sounds: each pair on its own finds the word typed the wrong way round, and nothing else changes
  const std::vector<std::vector<std::string>> fuzzy = {
      {"zongguo", "中国", "sangdian", "商店"},   // z c s = zh ch sh
      {"lanfang", "南方", "nanse", "蓝色"},      // n = l
      {"hangfa", "方法", "fenhao", "很好"},      // f = h
      {"lenshi", "认识", "rengjing", "冷静"},      // r = l
      {"shanhai", "上海", "tiangtang", "天堂"},  // an = ang
      {"fenzheng", "风筝", "zhengzheng", "真正"},  // en = eng
      {"beijin", "北京", "yingwei", "因为"},     // in = ing
  };
  for (size_t i = 0; i < fuzzy.size(); i++) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], "fanstype", 1u << i));
    for (size_t j = 0; j < fuzzy[i].size(); j += 2) {
      Expect(fuzzy[i][j] + " for " + fuzzy[i][j + 1], offers(fuzzy[i][j], fuzzy[i][j + 1]), "offered");
    }
    Expect("what was really typed stays first", Type(*session, "nihao").at(2), "你好");
    session->Clear();
  }
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", (1u << fuzzy.size()) - 1));
  Expect("all at once", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  Expect("lenggou for 能够 (n = l)", offers("lenggou", "能够"), "offered");
  Expect("renggou for 能够 (r = l = n)", offers("renggou", "能够"), "missing");
  Expect("zangsi for 展示 (two pairs in one syllable)", offers("zangsi", "展示"), "offered");
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("off again", offers("zongguo", "中国"), "missing");

  // The user's own phrases, in a file like the one that RimeEngine.kt writes
  const auto file = std::filesystem::path(argv[2]) / "custom_phrase.txt";
  const std::string mail = "me@example.com", road = "#1 在路上，马上到 👋", again = " 稍后回复你";
  session.reset();
  std::ofstream(file) << "# no comment\n"
                      << mail << "\tyx\t4\n" << road << "\tyx\t3\n" << again << "\tyx\t2\n" << "你好呀\tnihao\t1\n";
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 1));
  out = Type(*session, "yx");
  Expect("a phrase comes first", out.at(2), mail);
  Expect("then the others in their order", out.at(3) + "|" + out.at(4), road + "|" + again);
  Expect("and what else begins with the letters", out.size() > 6 ? "offered" : "missing", "offered");
  Expect("a phrase is not learned", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Process(' ');
  Expect("Space commits it", Split(session->Output(1)).at(0), mail);
  Expect("a comma as well", Type(*session, "yx,").at(0), mail + "，");
  for (int i = 0; i < 3; i++) {
    Type(*session, "yx");
    session->Select(1);
    Expect("another one chosen", Split(session->Output(1)).at(0), road);
  }
  Expect("the order stays", Type(*session, "yx").at(2), mail);
  session->Clear();
  Expect("not for a part of the letters", offers("y", mail), "missing");
  Expect("nor for more", offers("yxy", mail), "missing");
  out = Type(*session, "nihao");
  Expect("before a word with the same letters", out.at(2) + "|" + out.at(3), "你好呀|你好");
  session->Clear();
  Expect("other words as before", Type(*session, "jintiantianqizhenbucuo").at(2), "今天天气真不错");
  session->Clear();
  Expect("fuzzy sounds as well", offers("zongguo", "中国"), "offered");
  session->SetPrivate(true);
  Expect("also in private", offers("yx", mail), "offered");
  session->SetPrivate(false);
  session->Flush();
  session.reset();
  std::filesystem::remove(file);
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("gone without the file", offers("yx", mail), "missing");
  Expect("and nothing learned from it", offers("yx", road), "missing");

  // Double Pinyin: two keys for each syllable, and everything else as before
  const std::vector<std::vector<std::string>> schemes = {
      // 你好, 中国, 双, 爱, 今天 and 星星, where ing may be on the semicolon
      {"fanstype_flypy", "nihc", "vsgo", "ul", "ai", "jbtm", "xkxk"},
      {"fanstype_ziranma", "nihk", "vsgo", "ud", "ai", "jntm", "xyxy"},
      {"fanstype_mspy", "nihk", "vsgo", "ud", "ol", "jntm", "x;x;"},
      {"fanstype_sogou", "nihk", "vsgo", "ud", "ol", "jntm", "x;x;"},
      {"fanstype_abc", "nihk", "asgo", "vt", "ol", "jctw", "xyxy"},
      {"fanstype_ziguang", "nihq", "uhgo", "ig", "op", "jytf", "x;x;"},
      {"fanstype_jiajia", "nihd", "vygo", "ih", "as", "jltj", "xqxq"},
  };
  const std::vector<std::string> words = {"你好", "中国", "双", "爱", "今天", "星星"};
  for (const auto& scheme : schemes) {
    session.reset();
    session.reset(Session::Open(argv[1], argv[2], scheme[0].c_str(), 0));
    Expect("the engine starts with", session ? scheme[0] : "nothing", scheme[0]);
    for (size_t i = 0; i < words.size(); i++) Expect(scheme[i + 1], Type(*session, scheme[i + 1]).at(2), words[i]), session->Clear();
    Expect("shown in full", Type(*session, scheme[2]).at(1), "zhong guo");
    session->Process(kReturn);
    Expect("Enter commits the keys", Split(session->Output(1)).at(0), scheme[2]);
    Expect("English word", offers("hello", "hello"), "offered");
    for (char key : std::string(";")) session->Process(key);
    Expect("a semicolon on its own", Split(session->Output(1)).at(0), "；");
    Expect("behind a word", Type(*session, scheme[1] + ";").at(0), "你好；");
    Expect("behind a syllable of the user's own", Type(*session, scheme[3] + "'" + scheme[3] + ";").at(0).substr(0, 3), "双");
  }
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_flypy", 1));
  Expect("fuzzy sounds in double Pinyin", offers("zsgo", "中国"), "offered");
  // Words are learned for all ways of typing
  before = Type(*session, "uiui");
  session->Select(3);
  session->Output(0);
  session->Flush();
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 0));
  Expect("learned in double Pinyin", Type(*session, "shishi").at(2), before.at(5));
  session->Forget(0);
  session->Clear();
  Expect("full Pinyin without the fuzzy sounds", offers("zongguo", "中国"), "missing");

  // Going back to a word of which a part was chosen
  out = Type(*session, "nihao");
  const auto part = std::find(out.begin() + 2, out.end(), "你");
  Expect("a part of the word", part != out.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(part - out.begin() - 2));
  session->Process(kBackSpace);
  session->Process(' ');
  Expect("the first candidate again", Split(session->Output(1)).at(0), "你好");
  session->Clear();

  // Nine keys: A D G J M P T W, shown as the Pinyin of the first candidate
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_nine", 0));
  auto readings = [&] {
    std::string all;
    for (const auto& reading : session->Readings()) all += (all.empty() ? "" : " ") + reading;
    return all;
  };
  auto pick = [&](const std::string& reading) {
    const auto all = session->Readings();
    session->PickReading(static_cast<int>(std::find(all.begin(), all.end(), reading) - all.begin()));
  };
  out = Type(*session, "MGGAM");
  Expect("nine keys", out.at(2), "你好");
  Expect("shown in Pinyin", out.at(1), "ni hao");
  Expect("also the second time", Split(session->Output(1)).at(1), "ni hao");
  Expect("the most likely reading first", readings(), "ni mi");
  pick("mi");
  out = Split(session->Output(60));
  Expect("picked", out.at(1).substr(0, 3), "mi'");
  Expect("its characters", std::find(out.begin() + 2, out.end(), "米") != out.end() ? "offered" : "missing", "offered");
  Expect("not those of the others", std::find(out.begin() + 2, out.end(), "你") != out.end() ? "offered" : "missing", "missing");
  Expect("then the next syllable", readings().find("hao") != std::string::npos ? "offered" : readings(), "offered");
  session->Process(kBackSpace);
  Expect("Backspace takes it back", Split(session->Output(1)).at(1), "ni hao");
  pick("ni");
  pick("gao");
  Expect("both picked", Split(session->Output(1)).at(1), "ni'gao'");
  Expect("nothing left to pick", readings(), "");
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  Expect("Backspace twice: a key less", Split(session->Output(1)).at(1), "ni'ha");
  session->Clear();
  pick("ni");
  Expect("nothing to pick without keys", Split(session->Output(1)).at(1), "");
  Type(*session, "MG");
  pick("ni");
  Expect("goes on after a picked syllable", Type(*session, "GAM").at(1), "ni'hao");
  session->Process(' ');
  Expect("and is committed", Split(session->Output(1)).at(0), "你好");
  Type(*session, "MGG");
  pick("ni");
  Type(*session, "A");
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  session->Process(kBackSpace);
  Expect("the delimiter goes with the letter before it", Split(session->Output(1)).at(1), "n");
  session->Clear();
  out = Type(*session, "WW");
  Expect("the first letters of a word", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(std::find(out.begin() + 2, out.end(), "微信") - out.begin() - 2));
  session->Output(0);
  session->Flush();
  Expect("which are learned as well", Type(*session, "WW").at(2), "微信");
  session->Forget(0);
  Expect("and forgotten", session->IsLearned(0) ? "learned" : "not learned", "not learned");
  session->Clear();
  Expect("whole syllables before them", Type(*session, "WGMMG").at(1).find(' ') == std::string::npos ? "one" : "two", "one");
  session->Clear();
  Expect("a syllable that is not complete", Type(*session, "MGGA").at(1), "ni ha");
  session->Clear();
  Expect("a delimiter of the user's own", Type(*session, "WG'AM").at(1).substr(2, 1), "'");
  session->Clear();
  Expect("sentence", Type(*session, "MGWGAMWAGWAGMAJG").at(2), "你现在在哪里");
  session->Select(1);
  session->Clear();
  // Part of a word chosen: the rest is still in Pinyin
  Type(*session, "MGGAM");
  const auto offered = Split(session->Output(60));
  const auto single = std::find(offered.begin() + 2, offered.end(), "你");
  Expect("a single character", single != offered.end() ? "offered" : "missing", "offered");
  session->Select(static_cast<int>(single - offered.begin() - 2));
  Expect("then the rest", Split(session->Output(1)).at(1), "你hao");
  Expect("which can be picked too", readings().substr(0, 3), "hao");
  session->Process(kBackSpace);
  Expect("Backspace brings the whole word back", Split(session->Output(1)).at(1), "ni hao");
  session->Process(' ');
  Expect("with its first candidate", Split(session->Output(1)).at(0), "你好");
  // Keys that the candidate leaves over are letters and never the names of the keys
  Type(*session, "MGGAMWWWWWW");
  Expect("letters left over", Split(session->Output(1)).at(1), "ni haoWWWWWW");
  session->Commit();
  Expect("are committed as such", Split(session->Output(1)).at(0), "你好wwwwww");
  Expect("before a semicolon too", Type(*session, "MGGAMWWWWWW;").at(0), "你好wwwwww；");
  Expect("and a comma", Type(*session, "MGGAMWWWWWW,").at(0), "你好wwwwww，");
  Expect("letters that could be a word of their own", Type(*session, "MGGAMJJ,").at(0), "你好jj，");
  Expect("nothing left over", Type(*session, "MGGAM,").at(0), "你好，");
  Expect("letters only", Type(*session, "WWWWWW,").at(0), "wwwwww，");
  // Only the beginning of a syllable picked
  Type(*session, "WW");
  pick("w");
  Expect("a first letter", readings().find("x") != std::string::npos ? "offered" : readings(), "offered");
  pick("x");
  out = Split(session->Output(60));
  Expect("and another", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Clear();
  // Whatever is offered must lead to a candidate for all keys, if there was one before. Keys left over are in upper case.
  const auto covers = [](const std::vector<std::string>& shown) {
    return shown.size() > 2 && std::none_of(shown[1].begin(), shown[1].end(), [](char c) { return c >= 'A' && c <= 'Z'; });
  };
  for (const char* keys : {"M", "WW", "JJ", "MGGAM", "WGMMG", "WGMM", "MGWGAMWAG", "GGAMWAGWAG", "PGWGTP", "WWPJ", "WWPJW", "WW'PJ",
                           "W''W", "AGATJ", "AGGAT", "DWPJG", "AGATJAGATJ", "MG'GAMWA"}) {
    const bool is_covered = covers(Type(*session, keys));
    session->Clear();
    for (size_t i = 0;; i++) {
      Type(*session, keys);
      const auto all = session->Readings();
      if (all.empty()) Expect(std::string(keys) + " to pick from", "nothing", "something");
      if (i >= all.size()) break;
      session->PickReading(static_cast<int>(i));
      const auto shown = Split(session->Output(1));
      if (shown.size() < 3 || (is_covered && !covers(shown))) {
        Expect(std::string(keys) + " as " + all[i], shown.at(1), "a candidate for all keys");
      }
      session->Clear();
    }
    session->Clear();
  }
  out = Type(*session, "W'W");
  Expect("first letters with a delimiter", std::find(out.begin() + 2, out.end(), "微信") != out.end() ? "offered" : "missing", "offered");
  session->Clear();
  Type(*session, "MGGAM'");
  session->Process(kBackSpace);
  Expect("Backspace takes only a delimiter of the user's own", Split(session->Output(1)).at(1), "ni hao");
  session->Clear();
  for (char key : std::string("3.14")) session->Process(key);
  Expect("digits are digits", Split(session->Output(1)).at(0), ".");
  session->Clear();
  std::ofstream(file) << "# no comment\n" << mail << "\tWW\t1\n";
  session.reset();
  session.reset(Session::Open(argv[1], argv[2], "fanstype_nine", 1));
  out = Type(*session, "WW");
  Expect("a phrase on nine keys", out.at(2), mail);
  Expect("shows letters and no keys", out.at(1).find('W') == std::string::npos ? "letters" : out.at(1), "letters");
  session->Clear();
  Expect("fuzzy sounds on nine keys", offers("WMMGGTM", "中国"), "offered");
  session.reset();
  std::filesystem::remove(file);

  // Learned words on another phone: a directory of its own stands for it
  const auto here = std::filesystem::path(argv[2]), there = here / "there";
  const auto open = [&](const std::filesystem::path& user, const char* schema = "fanstype") {
    session.reset();  // before the next one opens the same words
    std::filesystem::create_directories(user / "import");
    session.reset(Session::Open(argv[1], user.c_str(), schema, 0));
  };
  const auto import = [&](const std::string& words, const char* name = "words") {
    std::ofstream(there / "import" / name) << words;
    open(there);
  };
  const auto choose = [&](const std::string& keys, const std::string& word) {
    const auto out = Type(*session, keys);
    const auto found = std::find(out.begin() + 2, out.end(), word);
    if (found == out.end()) Expect("choosing " + word, "missing", "offered");
    session->Select(static_cast<int>(found - out.begin()) - 2);
    session->Output(0);
    session->Flush();
  };
  const auto first = [&](const std::string& keys) {
    const auto out = Type(*session, keys);
    session->Clear();
    return out.at(2);
  };
  const auto records = [](const std::string& words) { return std::count(words.begin(), words.end(), '\n'); };
  open(here);
  const auto usual = Type(*session, "shishi");
  session->Clear();
  for (int i = 0; i < 3; i++) choose("shishi", usual.at(6));
  const auto snapshot = session->Words();
  Expect("a snapshot has the name of the dictionary", snapshot.find("#@/db_name\trime_ice\n") != std::string::npos ? "yes" : "no", "yes");
  Expect("and the word", snapshot.find("shi shi \t" + usual.at(6) + "\tc=3 ") != std::string::npos ? "yes" : "no", "yes");
  open(there);
  Expect("nothing learned on a new phone", first("shishi") == usual.at(6) ? "learned" : "not learned", "not learned");
  const auto other = Type(*session, "yiyi");
  session->Clear();
  choose("yiyi", other.at(5));
  import(snapshot);
  Expect("the word from the snapshot", first("shishi"), usual.at(6));
  Expect("and the one learned here", first("yiyi"), other.at(5));
  Expect("the snapshot is gone", std::filesystem::is_empty(there / "import") ? "yes" : "no", "yes");
  const auto once = session->Words();
  import(snapshot);
  Expect("the same again changes nothing", session->Words() == once ? "yes" : "no", "yes");
  open(there, "fanstype_flypy");
  Expect("in double Pinyin", first("uiui"), usual.at(6));
  open(there, "fanstype_nine");
  Expect("on nine keys", first("PGGPGG"), usual.at(6));
  // Someone who has typed for years: what was learned here must not count as forgotten for as long
  import("#@/tick\t3000000\nce shi \t测侍\tc=9 d=5 t=2999990\nold \t旧\tc=1 d=1 t=1\n", "years");
  Expect("a word from a long time of typing", first("ceshi"), "测侍");
  Expect("and still the one learned here", first("yiyi"), other.at(5));
  choose("shijian", "时间");
  Expect("which goes on learning", session->Words().find("\t时间\tc=1 d=1 t=3000001\n") != std::string::npos ? "yes" : "no", "yes");
  // The settings page reads the words while the keyboard is in use
  std::atomic<bool> is_typing = true;
  size_t fewest = session->Words().size();
  std::thread reader([&, words = session.get()] {
    while (is_typing) fewest = std::min(fewest, words->Words().size());
  });
  for (int i = 0; i < 300; i++) choose("shijian", "时间");
  is_typing = false;
  reader.join();
  Expect("reading while typing", fewest > snapshot.size() ? "complete" : "incomplete", "complete");
  // Forgotten here, so it stays that way
  Type(*session, "yiyi");
  session->Forget(0);
  session->Clear();
  import(once);
  Expect("a forgotten word", first("yiyi"), other.at(2));
  const auto count = records(session->Words());
  import("#@/tick\t9\nno word\nshi \t是\nshi \t是\tc=x d=1 t=1\nshi \t是\tc=1 d=1 t=10\n\t\t\t\n");
  import(std::string("PK\x03\x04\0\xff\t \t\n", 11));
  import(snapshot.substr(0, snapshot.find("#@/tick")));
  import(snapshot + "#@/tick\t18446744073709551615\n");
  Expect("what is no snapshot", std::to_string(records(session->Words())), std::to_string(count));
  Expect("changes nothing", first("ceshi"), "测侍");
  session.reset();
  std::filesystem::remove_all(there);

  // The prism cannot be written
  session.reset();
  const auto prism = std::filesystem::path(argv[2]) / "build";
  std::ofstream(prism / "file").put('x');
  std::filesystem::permissions(prism, std::filesystem::perms::owner_read | std::filesystem::perms::owner_exec);
  session.reset(Session::Open(argv[1], argv[2], "fanstype", 1));
  Expect("without a prism", session ? Type(*session, "nihao").at(2) : "no engine", "你好");
  std::filesystem::permissions(prism, std::filesystem::perms::owner_all);

  // Without its dictionary the engine must not start, whatever phrases there are: the app copies the dictionary anew then
  session.reset();
  std::ofstream(file) << "你\tni\t1\n";
  const auto broken = std::filesystem::path(argv[2]) / "broken", from = std::filesystem::path(argv[1]) / "build";
  std::filesystem::create_directories(broken / "build");
  for (const char* name : {"default.yaml", "fanstype.schema.yaml"})
    std::filesystem::copy_file(from / name, broken / "build" / name);
  session.reset(Session::Open(broken.c_str(), argv[2], "fanstype", 0));
  Expect("no dictionary", session ? "started" : "not started", "not started");
}
