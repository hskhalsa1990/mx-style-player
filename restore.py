# Puts flat files back into folders: "app__src__main__X.kt" -> "app/src/main/X.kt".
import os
import shutil

for name in os.listdir("."):
    if "__" in name and os.path.isfile(name):
        target = name.replace("__", "/")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.move(name, target)
        print("restored", target)
