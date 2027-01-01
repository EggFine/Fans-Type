#pragma once

#include <rime_api.h>

#include <map>
#include <memory>
#include <set>
#include <string>
#include <vector>

namespace rime {
class LevelDb;
}

// One Pinyin session. Free of Android code, so that session_test.cc can run it on the computer that builds it.
// Not thread-safe, except for Words: the caller stays on one thread at a time.
class Session {
 public:
  // shared_dir holds the compiled dictionary and is only read; learned words go to user_dir.
  // The user's own phrases are read from custom_phrase.txt there: text, tab, letters, tab, weight.
  // Snapshots from Words in user_dir/import are added to the learned words, and deleted.
  // schema is one of those in data/default.custom.yaml: how the keys spell a syllable.
  // fuzzy says which sounds count as the same: one bit for each pair in kFuzzy, in session.cc.
  // scheme belongs to the schema "fanstype_custom", which is made here: the user's own double Pinyin, see double_pinyin.h.
  // Returns null when the dictionary cannot be loaded.
  static Session* Open(const char* shared_dir, const char* user_dir, const char* schema, unsigned fuzzy, const char* scheme = "");
  ~Session();
  Session(const Session&) = delete;
  Session& operator=(const Session&) = delete;

  // key is an X11 key code. Returns whether the engine used it. With the schema for nine keys, which are the letters
  // A D G J M P T W, or for fourteen, A B C D E G J L M O Q T U Z, the text being composed is shown in Pinyin.
  // Strokes and Zhuyin are the letters in their schemas.
  bool Process(int key);
  // Whether the key would take the best candidate and begin something else, rather than going on with the word.
  bool Ends(int key);
  // Picks a candidate counted from the first one, whatever page librime thinks it shows.
  void Select(int index);
  // Whether the candidate comes from what was learned, and forgetting that. The word stays when the dictionary has it.
  bool IsLearned(int index);
  void Forget(int index);
  // How a candidate is, or would be, fixed to the first place: what was typed for it, and the word. Empty when it is no word.
  std::string PinAt(int index);
  // All words that are fixed, each as from PinAt, the first one first. A word that is being typed goes on with them.
  void SetPins(const std::vector<std::string>& pins);
  // What the next keys may spell, only where there are several letters on a key. The likely ones come first, then those for more keys.
  std::vector<std::string> Readings();
  // Settles for one of them. A Backspace right after it takes that back.
  void PickReading(int index);
  // Commits the best candidate for what is being composed.
  void Commit();
  void Clear();
  // While private, chosen words are not learned.
  void SetPrivate(bool is_private);
  // While traditional, candidates come in traditional characters. They are learned in simplified ones all the same.
  // Slow when it is turned on the first time.
  void SetTraditional(bool is_traditional);
  // Writes the last choice to disk. librime otherwise keeps it in memory until the next key, to be able to undo it.
  void Flush();
  // The learned words with how often and when each was chosen, as librime writes them to share them between computers.
  // Empty when they cannot be read. May be called while another thread uses the session, but not while that is deleted.
  std::string Words();

  // The text to commit, which is handed out once, then the text being composed, then up to count candidates.
  // Each is followed by a zero byte.
  std::string Output(int count);
  std::string Candidates(int from, int count);
  std::string ReadingList();

 private:
  Session(RimeApi* api, RimeSessionId id) : api_(api), id_(id) {}
  void ShowPinyin();
  size_t Reach(size_t from);
  bool GoesOn(const std::string& code);
  bool IsWhole(const std::string& code, int key);
  std::string TakeCommit();
  RimeApi* api_;
  RimeSessionId id_;
  std::shared_ptr<rime::LevelDb> words_;
  // With several letters on a key: the syllables, and what they may be abbreviated to, by the keys they are typed with. Empty otherwise.
  std::map<std::string, std::vector<std::string>> syllables_, initials_;
  bool is_wubi_ = false, has_tones_ = false;
  std::string alphabet_;  // the keys that spell words, with the delimiter where there is one
  std::set<std::string> long_shortcuts_;  // in Wubi: those of the user's phrases with more letters than a code
  std::string committed_;  // and not handed out yet
  std::string before_pick_;
  bool is_own_ = false;  // whether the keys follow a scheme that the user has made
};
