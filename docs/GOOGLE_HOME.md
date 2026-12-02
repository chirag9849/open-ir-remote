# Voice control with Google Home

This guide makes "Hey Google, turn on the projector" work. It takes about fifteen minutes, once.

## How it works

Google Home cannot talk to an IR blaster directly. So the app uses Sinric Pro, a smart-home service, as the link:

1. You say "Hey Google, turn on the projector".
2. Google Home tells Sinric Pro to switch on the device called "projector".
3. Sinric Pro passes the message to this app over the internet.
4. The app sends the projector's power code through the phone's IR blaster.

Sinric Pro is free for 3 devices. More devices cost $3 each per year, according to Sinric Pro's pricing page.

For this to work, the phone must be switched on, connected to the internet, and placed where it can "see" the devices. An old phone left on a shelf works well.

## Step 1: Make a Sinric Pro account

Sign up at [sinric.pro](https://sinric.pro). No card is needed for the free plan.

## Step 2: Add a device in Sinric Pro

For each thing you want to control by voice:

1. In the Sinric Pro portal, add a new device.
2. Give it the name you will say to Google, such as "Projector". Short, distinct names work best.
3. Choose the device type **Switch**.
4. Save it, then copy its **Device ID**: a long string of letters and numbers shown with the device.

## Step 3: Connect the app

1. In the app, open the device and paste the Device ID into **Sinric Pro device ID**. Make sure a **Power button** is chosen. Tap **Save**.
2. On the main screen, tap **Set up voice control**.
3. In the Sinric Pro portal, open the credentials section and copy your **App Key** and **App Secret** into the app. Tap **Save keys**.
4. Switch on **Stay connected**. Android may ask to allow notifications; allow it, so you can see the link's status.
5. The status should change to **Connected** within a few seconds.

The App Secret works like a password. The app keeps it on the phone and uses it only to check that commands really come from your Sinric Pro account.

## Step 4: Link Sinric Pro to Google Home

You do this once, from the Google Home app on any phone:

1. Open **Google Home** and tap **Add**.
2. Choose **Set up device**, then **Works with Google Home**.
3. Search for **Sinric Pro** and sign in with your Sinric Pro account.

Your Sinric Pro devices now appear in Google Home. Try "Hey Google, turn on the projector".

When you add more devices in Sinric Pro later, paste each new Device ID into the app and tap **Save**; the app reconnects by itself to pick it up. Then say "Hey Google, sync my devices".

## Step 5 (optional): One phrase for several devices

A Google Home routine can run several commands from one phrase. For example, "Hey Google, movie time" could turn on the projector and the speaker.

In the Google Home app, open **Automations**, add a new one, choose a voice starter ("When I say to Google Assistant"), and add an action for each device. Google renames these menus from time to time, so the exact words may differ.

## If it stops working

- **Status says "Not set up":** a key is missing, or no device has a Sinric Pro ID.
- **Status says "Reconnecting":** the phone has no internet, or the App Key is wrong. Copy the keys again.
- **Status says "Connected", but voice commands do nothing:** the App Secret is probably wrong. The app checks every command against it and ignores any that do not match. Copy the App Secret again and tap **Save keys**.
- **Works for a while, then stops:** the phone's battery saver closed the app. In the app's voice-control screen, tap **Open battery settings** and allow Open IR Remote to run in the background. Some phones also need the app "locked" in the recent-apps screen.
- **Google says it worked but nothing happened:** the phone cannot see the device, or the code is wrong. Test the Power button from the app first.
- **"Turn off" turns the device on:** the device has one power button that toggles. Google does not know whether the device is already on. Choose separate On and Off buttons if the device's code file has them.
