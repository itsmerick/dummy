import os

filepath = 'app/src/main/java/com/example/MainActivity.kt'
with open(filepath, 'r') as f:
    content = f.read()

target = '''                Text(
                    text = title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnBackgroundDark,
                    modifier = Modifier.padding(vertical = 8.dp)
                )'''

replacement = '''                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = title,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnBackgroundDark
                    )
                    Text(
                        text = "Made by rick",
                        fontSize = 12.sp,
                        color = OnBackgroundDark.copy(alpha = 0.6f)
                    )
                }'''

if target in content:
    content = content.replace(target, replacement)
    with open(filepath, 'w') as f:
        f.write(content)
        print("Watermark injected successfully.")
else:
    print("Target not found.")
