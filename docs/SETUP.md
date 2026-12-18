# SeekOS setup on a MacBook M1

## 1. Choose your workflow

**ZIP ke saath kaam karna hai** — Original ZIP ko coding session mein attach karo. ASTRA_PROMPTS.md ka first prompt paste karo. Local folder ka separate backup rakho. Agli phase latest returned ZIP se start karo.

**GitHub ke saath kaam karna hai** — Neeche local demo chalao, private repo banao, phir coding session ko us repo ka access do if available. Har phase separate branch par rakho. Ek hi phase par local aur ZIP copies mein independent edits avoid karo.

## 2. Open the project

Unzip once. Finder mein us folder ko open karo jisme pom.xml, mvnw, examples aur src dikhte hain. Agar Safari ne automatically extract kar diya hai toh dobara unzip mat karna.

Terminal mein cd likhkar ek space do, phir Finder se SeekOS folder drag karke Return dabao. Agar folder Downloads mein hai toh yeh bhi chalega.

```bash
cd ~/Downloads/SeekOS
pwd
ls -a
/usr/libexec/java_home -V
git --version
```

Java 21 already installed ho toh installation skip karo. Otherwise use Homebrew.

```bash
brew install --cask temurin@21
```

JDK 21 ko current terminal session ke liye select karo. Nayi terminal tab mein default Java alag ho toh yeh exports repeat karo.

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
javac -version
sh ./mvnw -v
sh ./mvnw clean verify
java -jar target/seekos.jar examples "binary search"
java -jar target/seekos.jar examples "getOrDefault"
```

Expected baseline is 8 passing tests, Algorithms.txt at line 1 and Frequency.java at line 7. Pehli build ko internet chahiye. Maven, JavaFX SDK, DB server, Node ya API key manually install karne ki zarurat nahi hai.

**IntelliJ IDEA** — File > Open se SeekOS folder choose karo. Maven project load hone do. Project SDK aur Maven runner JDK ko 21 par set karo. IDE mein existing project open karna hai. Terminal se upar wale commands chal sakte hain.

## 3. Create a private GitHub repository from this folder

GitHub par pehle se repository nahi banayi hai toh yeh method use karo. Suggested name SeekOS, description “Offline desktop search for source code and study notes”. The repository starts private.

```bash
git init -b main
git add .
git status --short
git commit -m "feat: add local text index, CLI, sample files and baseline tests"
```

Git identity missing ho toh apna actual name aur verified email git config user.name aur git config user.email se is repo mein set karo, phir commit repeat karo.

GitHub CLI missing ho toh brew install gh chalao. Existing login check karne ke liye gh auth status use karo. Agar login required hai toh browser se sign in karo.

```bash
gh auth login --web --git-protocol https
gh auth setup-git
gh repo create SeekOS --private --source=. --remote=origin --push
gh repo view --web
```

**Already created an empty repo on GitHub?** Skip gh repo create and use the two commands below after the local commit. Replace YOUR_USERNAME. Use this only when the remote is empty and origin is not set.

```bash
git remote add origin https://github.com/YOUR_USERNAME/SeekOS.git
git push -u origin main
```

Agar GitHub repo mein pehle se README ya commits hain toh clone that repo first, copy the starter contents including dotfiles into the clone, review changes, commit and push normally. Preserve any existing work. Never force-push to resolve this.

## 4. Each phase

1. Start from the latest reviewed source. For local Git, run git switch -c feat/sqlite-index for the first task.
2. Give the coding session the source folder, a ZIP or a connected repo. A repo name alone does not grant access.
3. Paste the prompt for one phase. Read the returned diff and test results. For ZIP delivery, extract outside the repo before merging the changes into your existing project. Preserve .git and your own work.
4. Run sh ./mvnw clean verify and repeat the demo from the updated README. Check git status --short. Never commit personal notes, generated databases, build output or tokens.
5. Once satisfied, commit to the branch, push and merge a reviewed pull request. Then begin the next phase from updated main.

## Fixes

- Missing pom.xml or mvnw usually means the terminal is one folder above the project.
- Wrong Java version means check both java -version and sh ./mvnw -v. They should report JDK 21.
- If Maven Central is inaccessible, report the actual download error to the coding session. Keep certificate checks and the wrapper checksum enabled.
- macOS permissions may block private folders. Start with examples only.
- Do not paste a token into a chat or commit it in the repository.

Official references • [Temurin 21](https://formulae.brew.sh/cask/temurin@21) · [GitHub CLI](https://cli.github.com/manual/gh_repo_create) · [Maven Wrapper](https://maven.apache.org/wrapper/)
